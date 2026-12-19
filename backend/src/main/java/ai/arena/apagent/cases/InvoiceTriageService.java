package ai.arena.apagent.cases;

import ai.arena.apagent.agent.AgentRun;
import ai.arena.apagent.agent.AgentRunStatus;
import ai.arena.apagent.agent.ExplanationPolicy;
import ai.arena.apagent.triage.InvoiceTriageEngine;
import ai.arena.apagent.triage.TriageResult;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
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

    public InvoiceCase submit(String ownerUsername, InvoiceSubmissionRequest invoice) {
        String duplicateKey = vendorInvoiceKey(invoice);
        boolean duplicate = duplicateKey != null && caseStore.existsByVendorInvoiceKey(duplicateKey);
        TriageResult result = triageEngine.evaluate(invoice, duplicate);
        Instant now = clock.instant();
        var initialEvent = new CaseEvent(now, ownerUsername, "SUBMITTED_AND_CHECKED", null);
        var invoiceCase = new InvoiceCase(
                UUID.randomUUID().toString(), ownerUsername, duplicateKey, invoice,
                result.status(), result.checks(), now, now, List.of(initialEvent), List.of()
        );
        return caseStore.save(invoiceCase);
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

    /** Single-instance serialization prevents a slow explanation append from overwriting a concurrent review. */
    public synchronized InvoiceCase recordAgentRun(
            String id,
            String username,
            boolean reviewer,
            CaseStatus expectedStatus,
            AgentRun run
    ) {
        InvoiceCase current = getFor(id, username, reviewer);
        if (current.status() != expectedStatus) {
            run = new AgentRun(run.at(), run.actor(), AgentRunStatus.STALE_CASE, run.provider(), run.model(),
                    null, List.of(), List.of(), ExplanationPolicy.nextStepFor(current.status()),
                    run.modelCalls(), run.toolCalls(), run.toolTrace(), "CASE_CHANGED_DURING_EXPLANATION",
                    "The case status changed while the explanation was running; no current recommendation was recorded.");
        }
        return caseStore.save(current.withAgentRun(run));
    }

    public synchronized InvoiceCase review(String id, String reviewerUsername, ReviewRequest request) {
        if (request == null || request.action() == null) {
            throw new WorkflowValidationException("Choose an explicit reviewer action.");
        }
        if ((request.action() == ReviewAction.RETURN || request.action() == ReviewAction.REJECT)
                && (request.reason() == null || request.reason().isBlank())) {
            throw new WorkflowValidationException("A reason is required for return or reject.");
        }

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
        return caseStore.save(current.withReview(nextStatus, now, reviewerUsername,
                request.action().name(), trimToNull(request.reason())));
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
