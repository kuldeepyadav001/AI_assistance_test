package ai.arena.apagent.cases.application;

import ai.arena.apagent.cases.api.InvoiceLineRequest;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.cases.api.ReviewRequest;
import ai.arena.apagent.cases.domain.CaseEvent;
import ai.arena.apagent.cases.domain.CaseNotFoundException;
import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.InvalidIdempotencyKeyException;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.domain.ReviewAction;
import ai.arena.apagent.cases.domain.TriageMetadata;
import ai.arena.apagent.cases.domain.WorkflowConflictException;
import ai.arena.apagent.cases.domain.WorkflowValidationException;
import ai.arena.apagent.agent.domain.AgentRun;
import ai.arena.apagent.agent.domain.AgentRunStatus;
import ai.arena.apagent.agent.domain.ExplanationPolicy;
import ai.arena.apagent.triage.InvoiceTriageEngine;
import ai.arena.apagent.triage.TriageResult;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class InvoiceTriageService {
    private final CaseStore caseStore;
    private final InvoiceTriageEngine triageEngine;
    private final Clock clock;

    public InvoiceTriageService(CaseStore caseStore, InvoiceTriageEngine triageEngine, Clock clock) {
        this.caseStore = caseStore;
        this.triageEngine = triageEngine;
        this.clock = clock;
    }

    /** Serializes duplicate check + insert inside the single local API process. */
    public synchronized InvoiceCase submit(String ownerUsername, InvoiceSubmissionRequest invoice) {
        return submit(ownerUsername, invoice, null);
    }

    /**
     * Accepts an optional HTTP idempotency key. The Mongo profile also has a unique partial index on
     * the digest, so same-key races across API instances collapse to one persisted case.
     */
    public synchronized InvoiceCase submit(String ownerUsername, InvoiceSubmissionRequest invoice, String idempotencyKey) {
        String key = normalizeIdempotencyKey(idempotencyKey);
        String idempotencyDigest = key == null ? null : sha256(ownerUsername.length() + ":" + ownerUsername + ":" + key);
        String requestFingerprint = key == null ? null : fingerprint(invoice);

        if (idempotencyDigest != null) {
            InvoiceCase existing = caseStore.findByIdempotencyDigest(idempotencyDigest).orElse(null);
            if (existing != null) {
                return replayOrConflict(existing, requestFingerprint);
            }
        }

        String duplicateKey = vendorInvoiceKey(invoice);
        boolean duplicate = duplicateKey != null && caseStore.existsByVendorInvoiceKey(duplicateKey);
        TriageResult result = triageEngine.evaluate(invoice, duplicate);
        Instant now = clock.instant();
        var initialEvent = new CaseEvent(now, ownerUsername, "SUBMITTED_AND_CHECKED", null);
        var metadata = new TriageMetadata(
                triageEngine.ruleVersion(),
                triageEngine.catalogVersion(),
                now,
                triageEngine.demoPriceTolerance(),
                triageEngine.priceToleranceSource()
        );
        var invoiceCase = new InvoiceCase(
                UUID.randomUUID().toString(), ownerUsername, duplicateKey, invoice,
                result.status(), result.checks(), now, now, List.of(initialEvent), List.of(),
                null, idempotencyDigest, requestFingerprint, metadata
        );
        try {
            return caseStore.save(invoiceCase);
        } catch (DuplicateKeyException exception) {
            if (idempotencyDigest != null) {
                InvoiceCase existing = caseStore.findByIdempotencyDigest(idempotencyDigest).orElse(null);
                if (existing != null) {
                    return replayOrConflict(existing, requestFingerprint);
                }
            }
            throw exception;
        }
    }

    private static InvoiceCase replayOrConflict(InvoiceCase existing, String requestFingerprint) {
        if (requestFingerprint == null || !requestFingerprint.equals(existing.requestFingerprint())) {
            throw new WorkflowConflictException(
                    "This Idempotency-Key was already used for a different invoice request.");
        }
        return existing;
    }

    private static String normalizeIdempotencyKey(String value) {
        if (value == null) {
            return null;
        }
        String key = value.trim();
        if (key.isEmpty()) {
            return null;
        }
        if (key.length() > 128 || key.chars().anyMatch(character -> character < 0x21 || character > 0x7e)) {
            throw new InvalidIdempotencyKeyException(
                    "Idempotency-Key must contain 1 to 128 visible ASCII characters with no spaces.");
        }
        return key;
    }

    private static String fingerprint(InvoiceSubmissionRequest invoice) {
        StringBuilder canonical = new StringBuilder();
        if (invoice == null) {
            append(canonical, null);
        } else {
            append(canonical, invoice.invoiceNumber());
            append(canonical, invoice.vendorId());
            append(canonical, invoice.purchaseOrderNumber());
            append(canonical, invoice.invoiceDate());
            append(canonical, invoice.currencyCode());
            append(canonical, invoice.subtotal());
            append(canonical, invoice.taxAmount());
            append(canonical, invoice.totalAmount());
            List<ai.arena.apagent.cases.api.InvoiceLineRequest> lines = invoice.lines();
            append(canonical, lines == null ? null : lines.size());
            if (lines != null) {
                for (var line : lines) {
                    if (line == null) {
                        append(canonical, null);
                        continue;
                    }
                    append(canonical, line.poLineId());
                    append(canonical, line.description());
                    append(canonical, line.quantity());
                    append(canonical, line.unitPrice());
                    append(canonical, line.lineAmount());
                }
            }
        }
        return sha256(canonical.toString());
    }

    private static void append(StringBuilder target, Object value) {
        if (value == null) {
            target.append("-1:");
            return;
        }
        String text = value instanceof java.math.BigDecimal decimal
                ? decimal.toPlainString()
                : value.toString();
        target.append(text.length()).append(':').append(text);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable in this Java runtime.", exception);
        }
    }

    public List<InvoiceCase> listFor(String username, boolean reviewer) {
        return caseStore.findAll().stream()
                .filter(invoiceCase -> reviewer || invoiceCase.ownerUsername().equals(username))
                .toList();
    }

    public InvoiceCase getFor(String id, String username, boolean reviewer) {
        InvoiceCase invoiceCase = caseStore.findById(id).orElseThrow(() -> new CaseNotFoundException(id));
        if (!reviewer && !invoiceCase.ownerUsername().equals(username)) {
            throw new CaseNotFoundException(id);
        }
        return invoiceCase;
    }

    /**
     * Serializes writes in one API process and retries optimistic conflicts after re-reading Mongo state.
     * If a reviewer changed the case while the model was running, the recorded run is marked stale.
     */
    public synchronized InvoiceCase recordAgentRun(
            String id,
            String username,
            boolean reviewer,
            CaseStatus expectedStatus,
            AgentRun run
    ) {
        for (int attempt = 0; attempt < 3; attempt++) {
            InvoiceCase current = getFor(id, username, reviewer);
            AgentRun toRecord = current.status() == expectedStatus ? run : staleRun(run, current.status());
            try {
                return caseStore.save(current.withAgentRun(toRecord));
            } catch (OptimisticLockingFailureException exception) {
                if (attempt == 2) {
                    throw new WorkflowConflictException("The case changed repeatedly while recording the explanation. Refresh and try again.");
                }
            }
        }
        throw new WorkflowConflictException("The explanation could not be recorded safely. Refresh the case and try again.");
    }

    private static AgentRun staleRun(AgentRun run, CaseStatus currentStatus) {
        return new AgentRun(run.at(), run.actor(), AgentRunStatus.STALE_CASE, run.provider(), run.model(),
                null, List.of(), List.of(), ExplanationPolicy.nextStepFor(currentStatus),
                run.modelCalls(), run.toolCalls(), run.toolTrace(), "CASE_CHANGED_DURING_EXPLANATION",
                "The case status changed while the explanation was running; no current recommendation was recorded.");
    }

    public synchronized InvoiceCase review(String id, String reviewerUsername, ReviewRequest request) {
        if (request == null || request.action() == null) {
            throw new WorkflowValidationException("Choose an explicit reviewer action.");
        }
        if ((request.action() == ReviewAction.RETURN || request.action() == ReviewAction.REJECT)
                && (request.reason() == null || request.reason().isBlank())) {
            throw new WorkflowValidationException("A reason is required for return or reject.");
        }

        for (int attempt = 0; attempt < 3; attempt++) {
            InvoiceCase current = caseStore.findById(id).orElseThrow(() -> new CaseNotFoundException(id));
            if (isTerminal(current.status())) {
                throw new WorkflowConflictException("This case already has a final reviewer decision.");
            }
            if (request.action() == ReviewAction.APPROVE_FOR_NEXT_STEP
                    && current.status() != CaseStatus.READY_FOR_REVIEW) {
                throw new WorkflowConflictException("Only a case that is ready for review can be approved for the next step.");
            }

            CaseStatus nextStatus = switch (request.action()) {
                case APPROVE_FOR_NEXT_STEP -> CaseStatus.APPROVED_FOR_NEXT_STEP;
                case RETURN -> CaseStatus.RETURNED;
                case REJECT -> CaseStatus.REJECTED;
            };
            Instant now = clock.instant();
            try {
                return caseStore.save(current.withReview(nextStatus, now, reviewerUsername,
                        request.action().name(), trimToNull(request.reason())));
            } catch (OptimisticLockingFailureException exception) {
                if (attempt == 2) {
                    throw new WorkflowConflictException("Another reviewer or case action changed this record. Refresh before retrying.");
                }
            }
        }
        throw new WorkflowConflictException("The review action could not be recorded safely. Refresh and try again.");
    }

    public static String vendorInvoiceKey(InvoiceSubmissionRequest invoice) {
        if (invoice == null || invoice.vendorId() == null || invoice.vendorId().isBlank()
                || invoice.invoiceNumber() == null || invoice.invoiceNumber().isBlank()) {
            return null;
        }
        return normalize(invoice.vendorId()) + "::" + normalize(invoice.invoiceNumber());
    }

    private static String normalize(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static boolean isTerminal(CaseStatus status) {
        return status == CaseStatus.APPROVED_FOR_NEXT_STEP
                || status == CaseStatus.RETURNED
                || status == CaseStatus.REJECTED;
    }
}
