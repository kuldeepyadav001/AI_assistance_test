package ai.arena.apagent.agent.domain;

import java.time.Instant;
import java.util.List;

public record AgentRun(
        Instant at,
        String actor,
        AgentRunStatus status,
        String provider,
        String model,
        String summary,
        String deterministicSummary,
        List<String> evidenceRefs,
        List<String> uncertainties,
        AgentNextStep nextStep,
        int modelCalls,
        int toolCalls,
        List<ToolCallTrace> toolTrace,
        String failureCode,
        String failureMessage
) {
    /** Compatibility constructor for stored/test fixtures created before deterministic summaries were added. */
    public AgentRun(
            Instant at,
            String actor,
            AgentRunStatus status,
            String provider,
            String model,
            String summary,
            List<String> evidenceRefs,
            List<String> uncertainties,
            AgentNextStep nextStep,
            int modelCalls,
            int toolCalls,
            List<ToolCallTrace> toolTrace,
            String failureCode,
            String failureMessage
    ) {
        this(at, actor, status, provider, model, summary, null, evidenceRefs, uncertainties,
                nextStep, modelCalls, toolCalls, toolTrace, failureCode, failureMessage);
    }

    public AgentRun {
        evidenceRefs = evidenceRefs == null ? List.of() : List.copyOf(evidenceRefs);
        uncertainties = uncertainties == null ? List.of() : List.copyOf(uncertainties);
        toolTrace = toolTrace == null ? List.of() : List.copyOf(toolTrace);
    }
}
