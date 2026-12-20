package ai.arena.apagent.cases.application;

import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.cases.api.ReviewRequest;
import ai.arena.apagent.cases.domain.CaseEvent;
import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.domain.ReviewAction;
import ai.arena.apagent.cases.persistence.InMemoryCaseStore;
import ai.arena.apagent.finance.SyntheticFinanceCatalog;
import ai.arena.apagent.triage.InvoiceTriageEngine;
import ai.arena.apagent.triage.InvoiceTriageEngineTest;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Exercises synthetic review-event observability without claiming a live reviewer-correction rate. */
class SyntheticReviewerOutcomeEvaluationTest {
    private static final String REVIEWER = "synthetic-reviewer";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void fixedSyntheticReviewerActionsAreAuditedWithRequiredReasons() {
        InMemoryCaseStore store = new InMemoryCaseStore();
        InvoiceTriageService service = new InvoiceTriageService(store,
                new InvoiceTriageEngine(new SyntheticFinanceCatalog()), CLOCK);
        List<ReviewScenario> dataset = List.of(
                new ReviewScenario("R01-approve", "EVAL-REVIEW-APPROVE", ReviewAction.APPROVE_FOR_NEXT_STEP, null,
                        CaseStatus.APPROVED_FOR_NEXT_STEP),
                new ReviewScenario("R02-return", "EVAL-REVIEW-RETURN", ReviewAction.RETURN,
                        "Request an updated synthetic receipt reference.", CaseStatus.RETURNED),
                new ReviewScenario("R03-reject", "EVAL-REVIEW-REJECT", ReviewAction.REJECT,
                        "Synthetic duplicate evidence confirmed.", CaseStatus.REJECTED)
        );

        EnumMap<ReviewAction, Integer> actionCounts = new EnumMap<>(ReviewAction.class);
        int requiredReasonCount = 0;
        int requiredReasonPresent = 0;
        int completeAuditEvents = 0;
        int persistedExpectedActions = 0;
        for (ReviewScenario scenario : dataset) {
            InvoiceCase submitted = service.submit("synthetic-requester", invoice(scenario.invoiceNumber()));
            assertEquals(CaseStatus.READY_FOR_REVIEW, submitted.status(), scenario.id());
            InvoiceCase reviewed = service.review(submitted.id(), REVIEWER,
                    new ReviewRequest(scenario.action(), scenario.reason()));
            CaseEvent event = reviewed.events().getLast();
            ReviewAction persistedAction = ReviewAction.valueOf(event.action());
            actionCounts.merge(persistedAction, 1, Integer::sum);
            if (persistedAction == scenario.action()) persistedExpectedActions++;
            boolean reasonRequired = persistedAction == ReviewAction.RETURN || persistedAction == ReviewAction.REJECT;
            if (reasonRequired) {
                requiredReasonCount++;
                if (event.reason() != null && !event.reason().isBlank()) requiredReasonPresent++;
            }
            if (REVIEWER.equals(event.actor()) && event.at() != null && event.action() != null
                    && reviewed.events().size() == 2 && reviewed.status() == scenario.expectedStatus()) {
                completeAuditEvents++;
            }
            assertEquals(scenario.expectedStatus(), reviewed.status(), scenario.id());
            assertEquals(scenario.reason(), event.reason(), scenario.id());
        }

        double actionPersistence = (double) persistedExpectedActions / dataset.size();
        double requiredReasonCompleteness = requiredReasonCount == 0 ? 1.0
                : (double) requiredReasonPresent / requiredReasonCount;
        System.out.printf("Synthetic reviewer workflow evaluation synthetic-ap-review-eval-v1: "
                        + "expected actions persisted=%d/%d, required reasons=%d/%d, complete audit events=%d/%d, "
                        + "action mix=%s, correction rate=NOT_MEASURED (no explicit correction label exists)%n",
                persistedExpectedActions, dataset.size(), requiredReasonPresent, requiredReasonCount,
                completeAuditEvents, dataset.size(), actionCounts);
        assertEquals(1.0, actionPersistence, 0.0001);
        assertEquals(1.0, requiredReasonCompleteness, 0.0001);
        assertEquals(dataset.size(), completeAuditEvents);
        assertEquals(Map.of(ReviewAction.APPROVE_FOR_NEXT_STEP, 1, ReviewAction.RETURN, 1, ReviewAction.REJECT, 1), actionCounts);
        assertNotNull(store.findAll().getFirst().triageMetadata());
    }

    private static InvoiceSubmissionRequest invoice(String invoiceNumber) {
        InvoiceSubmissionRequest template = InvoiceTriageEngineTest.validInvoice();
        return new InvoiceSubmissionRequest(invoiceNumber, template.vendorId(), template.purchaseOrderNumber(),
                template.invoiceDate(), template.currencyCode(), template.lines(), template.subtotal(),
                template.taxAmount(), template.totalAmount());
    }

    private record ReviewScenario(String id, String invoiceNumber, ReviewAction action, String reason,
                                  CaseStatus expectedStatus) {
    }
}
