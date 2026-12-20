package ai.arena.apagent.agent.application;

import ai.arena.apagent.agent.domain.AgentNextStep;
import ai.arena.apagent.cases.domain.CaseEvent;
import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.CheckOutcome;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.domain.RuleCheck;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeterministicCaseExplanationTest {
    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");

    @Test
    void explanationUsesRecordedOutcomesFindingsAndBackendNextStep() {
        InvoiceCase invoiceCase = caseOf(CaseStatus.ON_HOLD, List.of(
                new RuleCheck("REQUIRED_FIELDS", CheckOutcome.PASS, "Required fields are present.", List.of("INVOICE")),
                new RuleCheck("PO_REFERENCE", CheckOutcome.ON_HOLD, "The PO vendor does not match.", List.of("PO:PO-10")),
                new RuleCheck("RECEIPT_QUANTITY", CheckOutcome.NEEDS_INFORMATION, "A receipt record is missing.", List.of("RECEIPT:PO-10:LINE-1"))));

        String summary = DeterministicCaseExplanation.summaryFor(invoiceCase);

        assertTrue(summary.contains("Recorded case status: On hold."));
        assertTrue(summary.contains("1 passed, 1 need information, and 1 on hold"));
        assertTrue(summary.contains("PO REFERENCE (on hold): The PO vendor does not match."));
        assertTrue(summary.contains("RECEIPT QUANTITY (needs information): A receipt record is missing."));
        assertTrue(summary.endsWith("Backend next step: review the exception."));
        assertEquals(AgentNextStep.REVIEW_EXCEPTION, DeterministicCaseExplanation.nextStepFor(invoiceCase));
    }

    @Test
    void evidenceReferencesComeOnlyFromRecordedChecksAndAreDeduplicated() {
        InvoiceCase invoiceCase = caseOf(CaseStatus.READY_FOR_REVIEW, List.of(
                new RuleCheck("REQUIRED_FIELDS", CheckOutcome.PASS, "Fields are present.", List.of("INVOICE", "PO:PO-10")),
                new RuleCheck("PO_REFERENCE", CheckOutcome.PASS, "PO is linked.", List.of("PO:PO-10", "VENDOR:V-100"))));

        assertEquals(List.of("INVOICE", "PO:PO-10", "VENDOR:V-100"),
                DeterministicCaseExplanation.evidenceReferences(invoiceCase));
        assertEquals("Deterministic checks: 2 passed, 0 need information, and 0 on hold. No non-passing check was recorded.",
                DeterministicCaseExplanation.checksSummaryFor(invoiceCase));
    }

    @Test
    void emptyChecksStillProduceAStableBackendExplanation() {
        InvoiceCase invoiceCase = caseOf(CaseStatus.NEEDS_INFORMATION, List.of());

        String summary = DeterministicCaseExplanation.summaryFor(invoiceCase);

        assertTrue(summary.contains("Recorded case status: Needs information."));
        assertTrue(summary.contains("No non-passing check was recorded."));
        assertTrue(summary.endsWith("Backend next step: request the missing information."));
        assertEquals(List.of(), DeterministicCaseExplanation.evidenceReferences(invoiceCase));
    }

    private static InvoiceCase caseOf(CaseStatus status, List<RuleCheck> checks) {
        return new InvoiceCase("case-det", "requester", "V-100::INV-1",
                new InvoiceSubmissionRequest("INV-1", "V-100", "PO-10", null, "INR",
                        List.of(), null, null, null),
                status, checks, NOW, NOW,
                List.of(new CaseEvent(NOW, "requester", "SUBMITTED_AND_CHECKED", null)), List.of());
    }
}
