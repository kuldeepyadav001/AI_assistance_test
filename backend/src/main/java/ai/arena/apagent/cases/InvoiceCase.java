package ai.arena.apagent.cases;

import ai.arena.apagent.agent.AgentRun;
import ai.arena.apagent.agent.AgentRunStatus;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document(collection = "ap_invoice_cases")
public record InvoiceCase(
        @Id String id,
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
    public InvoiceCase {
        checks = checks == null ? List.of() : List.copyOf(checks);
        events = events == null ? List.of() : List.copyOf(events);
        agentRuns = agentRuns == null ? List.of() : List.copyOf(agentRuns);
    }

    public InvoiceCase withReview(CaseStatus nextStatus, Instant at, String reviewer, String action, String reason) {
        var updatedEvents = new ArrayList<>(events);
        updatedEvents.add(new CaseEvent(at, reviewer, action, reason));
        return new InvoiceCase(id, ownerUsername, vendorInvoiceKey, invoice, nextStatus, checks,
                createdAt, at, updatedEvents, agentRuns);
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
                createdAt, run.at(), updatedEvents, updatedRuns);
    }
}
