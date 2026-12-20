package ai.arena.apagent.cases.domain;

import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.agent.domain.AgentRun;
import ai.arena.apagent.agent.domain.AgentRunStatus;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document(collection = "ap_invoice_cases")
@CompoundIndex(name = "ap_case_owner_created_idx", def = "{'ownerUsername': 1, 'createdAt': -1}")
public record InvoiceCase(
        @Id String id,
        String ownerUsername,
        @Indexed(name = "ap_case_vendor_invoice_idx") String vendorInvoiceKey,
        InvoiceSubmissionRequest invoice,
        CaseStatus status,
        List<RuleCheck> checks,
        Instant createdAt,
        Instant updatedAt,
        List<CaseEvent> events,
        List<AgentRun> agentRuns,
        @Version Long version,
        @Indexed(name = "ap_case_idempotency_digest_unique_idx", unique = true,
                partialFilter = "{'idempotencyDigest': {'$type': 'string'}}")
        String idempotencyDigest,
        String requestFingerprint,
        TriageMetadata triageMetadata
) {
    /** Compatibility constructor for tests and any pre-versioned in-memory fixtures. */
    public InvoiceCase(
            String id,
            String ownerUsername,
            String vendorInvoiceKey,
            InvoiceSubmissionRequest invoice,
            CaseStatus status,
            List<RuleCheck> checks,
            Instant createdAt,
            Instant updatedAt,
            List<CaseEvent> events,
            List<AgentRun> agentRuns
    ) {
        this(id, ownerUsername, vendorInvoiceKey, invoice, status, checks, createdAt, updatedAt,
                events, agentRuns, null, null, null, null);
    }

    public InvoiceCase {
        checks = checks == null ? List.of() : List.copyOf(checks);
        events = events == null ? List.of() : List.copyOf(events);
        agentRuns = agentRuns == null ? List.of() : List.copyOf(agentRuns);
    }

    public InvoiceCase withReview(CaseStatus nextStatus, Instant at, String reviewer, String action, String reason) {
        var updatedEvents = new ArrayList<>(events);
        updatedEvents.add(new CaseEvent(at, reviewer, action, reason));
        return new InvoiceCase(id, ownerUsername, vendorInvoiceKey, invoice, nextStatus, checks,
                createdAt, at, updatedEvents, agentRuns, version, idempotencyDigest, requestFingerprint, triageMetadata);
    }

    public InvoiceCase withAgentRun(AgentRun run) {
        var updatedRuns = new ArrayList<>(agentRuns);
        updatedRuns.add(run);
        var updatedEvents = new ArrayList<>(events);
        String action = switch (run.status()) {
            case GENERATED -> "AI_EXPLANATION_GENERATED";
            case DISABLED -> "AI_EXPLANATION_DISABLED";
            case STALE_CASE -> "AI_EXPLANATION_STALE";
            default -> "AI_EXPLANATION_FAILED";
        };
        String reason = run.status() == AgentRunStatus.GENERATED ? null : run.failureMessage();
        updatedEvents.add(new CaseEvent(run.at(), run.actor(), action, reason));
        return new InvoiceCase(id, ownerUsername, vendorInvoiceKey, invoice, status, checks,
                createdAt, run.at(), updatedEvents, updatedRuns, version, idempotencyDigest, requestFingerprint, triageMetadata);
    }
}
