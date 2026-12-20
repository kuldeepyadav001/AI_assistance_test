package ai.arena.apagent.triage;

import ai.arena.apagent.cases.domain.CaseStatus;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TriageEvaluationMetricsTest {
    @Test
    void separatesFalseClearanceFromFalseEscalationAndBuildsConfusionMatrix() {
        TriageEvaluationMetrics metrics = TriageEvaluationMetrics.calculate(
                List.of(CaseStatus.ON_HOLD, CaseStatus.READY_FOR_REVIEW, CaseStatus.NEEDS_INFORMATION),
                List.of(CaseStatus.READY_FOR_REVIEW, CaseStatus.ON_HOLD, CaseStatus.NEEDS_INFORMATION));

        assertEquals(3, metrics.sampleCount());
        assertEquals(1, metrics.correctCount());
        assertEquals(1.0 / 3.0, metrics.statusAccuracy(), 0.0001);
        assertEquals(2, metrics.expectedEscalations());
        assertEquals(2, metrics.predictedEscalations());
        assertEquals(1, metrics.trueEscalations());
        assertEquals(1, metrics.falseEscalations());
        assertEquals(1, metrics.missedEscalations());
        assertEquals(1, metrics.falseClearances());
        assertEquals(0.5, metrics.escalationPrecision(), 0.0001);
        assertEquals(0.5, metrics.escalationRecall(), 0.0001);
        assertEquals(1, metrics.confusionMatrix().get(CaseStatus.ON_HOLD).get(CaseStatus.READY_FOR_REVIEW));
        assertEquals(1, metrics.confusionMatrix().get(CaseStatus.READY_FOR_REVIEW).get(CaseStatus.ON_HOLD));
        assertEquals(1, metrics.perStatus().get(CaseStatus.NEEDS_INFORMATION).truePositive());
    }

    @Test
    void rejectsEmptyOrMisalignedEvaluationVectors() {
        assertThrows(IllegalArgumentException.class,
                () -> TriageEvaluationMetrics.calculate(List.of(), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> TriageEvaluationMetrics.calculate(List.of(CaseStatus.ON_HOLD), List.of()));
    }
}
