package ai.arena.apagent.cases;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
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
        List<CaseEvent> events
) {
    public InvoiceCase {
        checks = checks == null ? List.of() : List.copyOf(checks);
        events = events == null ? List.of() : List.copyOf(events);
    }

    public InvoiceCase withReview(CaseStatus nextStatus, Instant at, String reviewer, String action, String reason) {
        var updatedEvents = new java.util.ArrayList<>(events);
        updatedEvents.add(new CaseEvent(at, reviewer, action, reason));
        return new InvoiceCase(id, ownerUsername, vendorInvoiceKey, invoice, nextStatus, checks, createdAt, at, updatedEvents);
    }
}
