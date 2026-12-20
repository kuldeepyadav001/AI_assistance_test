package ai.arena.apagent.triage;

import ai.arena.apagent.cases.domain.CaseStatus;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Small test-only metric calculator for the fixed synthetic triage set. */
record TriageEvaluationMetrics(
        int sampleCount,
        int correctCount,
        double statusAccuracy,
        int expectedEscalations,
        int predictedEscalations,
        int trueEscalations,
        int falseEscalations,
        int missedEscalations,
        int falseClearances,
        double escalationPrecision,
        double escalationRecall,
        Map<CaseStatus, Integer> expectedDistribution,
        Map<CaseStatus, Integer> predictedDistribution,
        Map<CaseStatus, Map<CaseStatus, Integer>> confusionMatrix,
        Map<CaseStatus, ClassMetrics> perStatus
) {
    static TriageEvaluationMetrics calculate(List<CaseStatus> expected, List<CaseStatus> predicted) {
        Objects.requireNonNull(expected, "expected statuses");
        Objects.requireNonNull(predicted, "predicted statuses");
        if (expected.isEmpty() || expected.size() != predicted.size()) {
            throw new IllegalArgumentException("Expected and predicted triage statuses must have the same non-zero size.");
        }

        EnumMap<CaseStatus, Integer> expectedDistribution = zeroCounts();
        EnumMap<CaseStatus, Integer> predictedDistribution = zeroCounts();
        EnumMap<CaseStatus, EnumMap<CaseStatus, Integer>> confusion = new EnumMap<>(CaseStatus.class);
        for (CaseStatus status : CaseStatus.values()) {
            confusion.put(status, zeroCounts());
        }

        int correct = 0;
        int expectedEscalations = 0;
        int predictedEscalations = 0;
        int trueEscalations = 0;
        int falseEscalations = 0;
        int missedEscalations = 0;
        int falseClearances = 0;
        for (int index = 0; index < expected.size(); index++) {
            CaseStatus expectedStatus = Objects.requireNonNull(expected.get(index), "expected status");
            CaseStatus predictedStatus = Objects.requireNonNull(predicted.get(index), "predicted status");
            expectedDistribution.merge(expectedStatus, 1, Integer::sum);
            predictedDistribution.merge(predictedStatus, 1, Integer::sum);
            confusion.get(expectedStatus).merge(predictedStatus, 1, Integer::sum);
            if (expectedStatus == predictedStatus) correct++;

            boolean expectedEscalation = expectedStatus != CaseStatus.READY_FOR_REVIEW;
            boolean predictedEscalation = predictedStatus != CaseStatus.READY_FOR_REVIEW;
            if (expectedEscalation) expectedEscalations++;
            if (predictedEscalation) predictedEscalations++;
            if (expectedEscalation && predictedEscalation) trueEscalations++;
            if (!expectedEscalation && predictedEscalation) falseEscalations++;
            if (expectedEscalation && !predictedEscalation) missedEscalations++;
            if (expectedEscalation && predictedStatus == CaseStatus.READY_FOR_REVIEW) falseClearances++;
        }

        EnumMap<CaseStatus, ClassMetrics> perStatus = new EnumMap<>(CaseStatus.class);
        for (CaseStatus status : CaseStatus.values()) {
            int truePositive = confusion.get(status).get(status);
            int falsePositive = predictedDistribution.get(status) - truePositive;
            int falseNegative = expectedDistribution.get(status) - truePositive;
            perStatus.put(status, new ClassMetrics(truePositive, falsePositive, falseNegative,
                    ratio(truePositive, truePositive + falsePositive),
                    ratio(truePositive, truePositive + falseNegative)));
        }

        EnumMap<CaseStatus, Map<CaseStatus, Integer>> immutableConfusion = new EnumMap<>(CaseStatus.class);
        confusion.forEach((status, row) -> immutableConfusion.put(status,
                Collections.unmodifiableMap(new EnumMap<>(row))));
        return new TriageEvaluationMetrics(
                expected.size(), correct, ratio(correct, expected.size()), expectedEscalations,
                predictedEscalations, trueEscalations, falseEscalations, missedEscalations,
                falseClearances, ratio(trueEscalations, trueEscalations + falseEscalations),
                ratio(trueEscalations, trueEscalations + missedEscalations),
                Collections.unmodifiableMap(new EnumMap<>(expectedDistribution)),
                Collections.unmodifiableMap(new EnumMap<>(predictedDistribution)),
                Collections.unmodifiableMap(immutableConfusion),
                Collections.unmodifiableMap(perStatus)
        );
    }

    private static EnumMap<CaseStatus, Integer> zeroCounts() {
        EnumMap<CaseStatus, Integer> counts = new EnumMap<>(CaseStatus.class);
        for (CaseStatus status : CaseStatus.values()) counts.put(status, 0);
        return counts;
    }

    private static double ratio(int numerator, int denominator) {
        return denominator == 0 ? 0.0 : (double) numerator / denominator;
    }

    record ClassMetrics(int truePositive, int falsePositive, int falseNegative, double precision, double recall) {
    }
}
