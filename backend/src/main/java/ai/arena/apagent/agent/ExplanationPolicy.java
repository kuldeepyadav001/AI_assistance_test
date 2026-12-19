package ai.arena.apagent.agent;

import ai.arena.apagent.cases.CaseStatus;

public final class ExplanationPolicy {
    private ExplanationPolicy() {
    }

    public static AgentNextStep nextStepFor(CaseStatus status) {
        return switch (status) {
            case READY_FOR_REVIEW -> AgentNextStep.HUMAN_REVIEW;
            case NEEDS_INFORMATION -> AgentNextStep.REQUEST_INFORMATION;
            case ON_HOLD -> AgentNextStep.REVIEW_EXCEPTION;
            case APPROVED_FOR_NEXT_STEP, RETURNED, REJECTED -> AgentNextStep.NO_AUTOMATED_ACTION;
        };
    }
}
