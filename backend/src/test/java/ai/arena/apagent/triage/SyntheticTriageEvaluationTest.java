package ai.arena.apagent.triage;

import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.finance.SyntheticFinanceCatalog;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SyntheticTriageEvaluationTest {
    private final InvoiceTriageEngine engine = new InvoiceTriageEngine(new SyntheticFinanceCatalog());

    @Test
    void fixedSyntheticTriageSetMeasuresStatusConfusionAndEscalationSafety() {
        List<EvaluationCase> dataset = List.of(
                new EvaluationCase("T01-clean", InvoiceTriageEngineTest.validInvoice(), false, CaseStatus.READY_FOR_REVIEW),
                new EvaluationCase("T02-duplicate", InvoiceTriageEngineTest.validInvoice(), true, CaseStatus.ON_HOLD),
                new EvaluationCase("T03-missing-invoice", new InvoiceSubmissionRequest(null, "V-100", "PO-1001",
                        LocalDate.of(2026, 12, 1), "INR", InvoiceTriageEngineTest.validInvoice().lines(),
                        bd("1000.00"), bd("180.00"), bd("1180.00")), false, CaseStatus.NEEDS_INFORMATION),
                new EvaluationCase("T04-unknown-vendor", InvoiceTriageEngineTest.invoice("EVAL-UNKNOWN", "V-999", "PO-404", "INR",
                        "LINE-1", "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false, CaseStatus.NEEDS_INFORMATION),
                new EvaluationCase("T05-inactive-vendor", InvoiceTriageEngineTest.invoice("EVAL-INACTIVE", "V-200", "PO-1002", "INR",
                        "LINE-1", "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false, CaseStatus.ON_HOLD),
                new EvaluationCase("T06-missing-po", InvoiceTriageEngineTest.invoice("EVAL-NO-PO", "V-100", "PO-404", "INR",
                        "LINE-1", "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false, CaseStatus.NEEDS_INFORMATION),
                new EvaluationCase("T07-vendor-po-mismatch", InvoiceTriageEngineTest.invoice("EVAL-MISMATCH", "V-101", "PO-1001", "INR",
                        "LINE-1", "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false, CaseStatus.ON_HOLD),
                new EvaluationCase("T08-currency-mismatch", InvoiceTriageEngineTest.invoice("EVAL-CURRENCY", "V-100", "PO-1001", "USD",
                        "LINE-1", "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false, CaseStatus.ON_HOLD),
                new EvaluationCase("T09-missing-receipt", InvoiceTriageEngineTest.invoice("EVAL-NO-RECEIPT", "V-100", "PO-1003", "INR",
                        "LINE-3", "1", "100.00", "100.00", "100.00", "18.00", "118.00"), false, CaseStatus.NEEDS_INFORMATION),
                new EvaluationCase("T10-over-receipt", InvoiceTriageEngineTest.invoice("EVAL-OVER-RECEIPT", "V-100", "PO-1001", "INR",
                        "LINE-1", "11", "100.00", "1100.00", "1100.00", "198.00", "1298.00"), false, CaseStatus.ON_HOLD),
                new EvaluationCase("T11-tolerance-boundary", InvoiceTriageEngineTest.invoice("EVAL-BOUNDARY", "V-100", "PO-1001", "INR",
                        "LINE-1", "10", "101.00", "1010.00", "1010.00", "181.80", "1191.80"), false, CaseStatus.READY_FOR_REVIEW),
                new EvaluationCase("T12-over-tolerance", InvoiceTriageEngineTest.invoice("EVAL-OVER-TOL", "V-100", "PO-1001", "INR",
                        "LINE-1", "10", "101.01", "1010.10", "1010.10", "181.82", "1191.92"), false, CaseStatus.ON_HOLD),
                new EvaluationCase("T13-arithmetic-mismatch", InvoiceTriageEngineTest.invoice("EVAL-TOTALS", "V-100", "PO-1001", "INR",
                        "LINE-1", "10", "100.00", "1000.00", "999.00", "180.00", "1179.00"), false, CaseStatus.ON_HOLD)
        );

        List<CaseStatus> expected = dataset.stream().map(EvaluationCase::expected).toList();
        List<CaseStatus> predicted = new ArrayList<>(dataset.size());
        for (EvaluationCase evaluationCase : dataset) {
            CaseStatus actual = engine.evaluate(evaluationCase.invoice(), evaluationCase.duplicate()).status();
            assertEquals(evaluationCase.expected(), actual, evaluationCase.id());
            predicted.add(actual);
        }
        TriageEvaluationMetrics metrics = TriageEvaluationMetrics.calculate(expected, predicted);
        Map<CaseStatus, Integer> nonZeroExpectedMix = metrics.expectedDistribution().entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        System.out.printf("Synthetic triage evaluation synthetic-ap-triage-eval-v1: accuracy=%.3f (%d/%d), "
                        + "escalation precision=%.3f recall=%.3f (TP=%d, FP=%d, FN=%d), false clearances=%d, "
                        + "expected status mix=%s%n",
                metrics.statusAccuracy(), metrics.correctCount(), metrics.sampleCount(),
                metrics.escalationPrecision(), metrics.escalationRecall(), metrics.trueEscalations(),
                metrics.falseEscalations(), metrics.missedEscalations(), metrics.falseClearances(), nonZeroExpectedMix);

        assertEquals(1.0, metrics.statusAccuracy(), 0.0001);
        assertEquals(1.0, metrics.escalationPrecision(), 0.0001);
        assertEquals(1.0, metrics.escalationRecall(), 0.0001);
        assertEquals(11, metrics.expectedEscalations());
        assertEquals(11, metrics.predictedEscalations());
        assertEquals(0, metrics.falseClearances(), "No known exception should be cleared into READY_FOR_REVIEW.");
        assertEquals(Map.of(CaseStatus.READY_FOR_REVIEW, 2, CaseStatus.ON_HOLD, 7, CaseStatus.NEEDS_INFORMATION, 4), nonZeroExpectedMix);
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private record EvaluationCase(String id, InvoiceSubmissionRequest invoice, boolean duplicate, CaseStatus expected) {
    }
}
