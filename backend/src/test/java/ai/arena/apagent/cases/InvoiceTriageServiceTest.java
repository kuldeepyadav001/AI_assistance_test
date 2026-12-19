package ai.arena.apagent.cases;

import ai.arena.apagent.agent.AgentNextStep;
import ai.arena.apagent.agent.AgentRun;
import ai.arena.apagent.agent.AgentRunStatus;
import ai.arena.apagent.agent.ToolCallTrace;
import ai.arena.apagent.agent.ToolTraceStatus;
import ai.arena.apagent.finance.SyntheticFinanceCatalog;
import ai.arena.apagent.triage.InvoiceTriageEngine;
import ai.arena.apagent.triage.InvoiceTriageEngineTest;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InvoiceTriageServiceTest {
    private final InMemoryCaseStore store = new InMemoryCaseStore();
    private final InvoiceTriageService service = new InvoiceTriageService(
            store,
            new InvoiceTriageEngine(new SyntheticFinanceCatalog()),
            Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC)
    );

    @Test
    void normalizedVendorInvoicePairIsFlaggedAsDuplicate() {
        service.submit("requester", InvoiceTriageEngineTest.validInvoice());
        var duplicate = new InvoiceSubmissionRequest(
                " inv-100 ", " v-100 ", "PO-1001",
                java.time.LocalDate.of(2026, 12, 1), "INR",
                InvoiceTriageEngineTest.validInvoice().lines(),
                new java.math.BigDecimal("1000.00"), new java.math.BigDecimal("180.00"), new java.math.BigDecimal("1180.00")
        );

        InvoiceCase result = service.submit("requester", duplicate);
        assertEquals(CaseStatus.ON_HOLD, result.status());
    }

    @Test
    void requesterCannotResolveCaseDirectlyThroughWorkflowService() {
        InvoiceCase submitted = service.submit("requester", InvoiceTriageEngineTest.validInvoice());
        assertThrows(WorkflowValidationException.class,
                () -> service.review(submitted.id(), "requester", new ReviewRequest(ReviewAction.RETURN, "")));
        assertEquals(CaseStatus.READY_FOR_REVIEW, store.findById(submitted.id()).orElseThrow().status());
    }

    @Test
    void requesterCanOnlyListAndReadTheirOwnCases() {
        InvoiceCase submitted = service.submit("requester", InvoiceTriageEngineTest.validInvoice());
        assertEquals(1, service.listFor("requester", false).size());
        assertEquals(0, service.listFor("another-requester", false).size());
        assertThrows(CaseNotFoundException.class, () -> service.getFor(submitted.id(), "another-requester", false));
        assertEquals(submitted.id(), service.getFor(submitted.id(), "reviewer", true).id());
    }

    @Test
    void heldCaseCannotBeApprovedForNextStep() {
        InvoiceCase submitted = service.submit("requester", InvoiceTriageEngineTest.invoice(
                "INV-HELD", "V-100", "PO-1001", "INR", "LINE-1",
                "11", "100.00", "1100.00", "1100.00", "198.00", "1298.00"));
        assertEquals(CaseStatus.ON_HOLD, submitted.status());
        assertThrows(WorkflowConflictException.class,
                () -> service.review(submitted.id(), "reviewer", new ReviewRequest(ReviewAction.APPROVE_FOR_NEXT_STEP, null)));
        assertEquals(CaseStatus.ON_HOLD, store.findById(submitted.id()).orElseThrow().status());
    }

    @Test
    void reviewerActionIsRecordedAndDoesNotPostInvoice() {
        InvoiceCase submitted = service.submit("requester", InvoiceTriageEngineTest.validInvoice());
        InvoiceCase reviewed = service.review(submitted.id(), "reviewer",
                new ReviewRequest(ReviewAction.APPROVE_FOR_NEXT_STEP, null));

        assertEquals(CaseStatus.APPROVED_FOR_NEXT_STEP, reviewed.status());
        assertEquals("APPROVE_FOR_NEXT_STEP", reviewed.events().getLast().action());
        assertEquals(2, reviewed.events().size());
    }

    @Test
    void explanationFinishingAfterAReviewStateChangeIsMarkedStale() {
        InvoiceCase submitted = service.submit("requester", InvoiceTriageEngineTest.validInvoice());
        Instant reviewedAt = Instant.parse("2026-12-01T10:00:30Z");
        store.save(submitted.withReview(CaseStatus.RETURNED, reviewedAt, "reviewer", "RETURN", "Please verify the invoice."));
        AgentRun generated = new AgentRun(reviewedAt, "requester", AgentRunStatus.GENERATED,
                "llama.cpp via Spring AI OpenAI-compatible API", "local-model", "The invoice is ready for review.",
                List.of("INVOICE"), List.of(), AgentNextStep.HUMAN_REVIEW, 2, 1,
                List.of(new ToolCallTrace("lookup_vendor_record", ToolTraceStatus.SUCCEEDED, 4, "Vendor record read.")),
                null, null);

        InvoiceCase result = service.recordAgentRun(submitted.id(), "requester", false,
                CaseStatus.READY_FOR_REVIEW, generated);

        assertEquals(CaseStatus.RETURNED, result.status());
        assertEquals(submitted.checks(), result.checks());
        AgentRun recorded = result.agentRuns().getLast();
        assertEquals(AgentRunStatus.STALE_CASE, recorded.status());
        assertEquals(AgentNextStep.NO_AUTOMATED_ACTION, recorded.nextStep());
        assertEquals("CASE_CHANGED_DURING_EXPLANATION", recorded.failureCode());
        assertNull(recorded.summary());
        assertEquals("AI_EXPLANATION_STALE", result.events().getLast().action());
    }

    @Test
    void returnRequiresReasonAndDoesNotChangeTheCase() {
        InvoiceCase submitted = service.submit("requester", InvoiceTriageEngineTest.validInvoice());
        assertThrows(WorkflowValidationException.class,
                () -> service.review(submitted.id(), "reviewer", new ReviewRequest(ReviewAction.RETURN, "  ")));
        assertEquals(CaseStatus.READY_FOR_REVIEW, store.findById(submitted.id()).orElseThrow().status());
    }
}
