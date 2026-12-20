package ai.arena.apagent.agent.domain;

public record ToolCallTrace(
        String toolName,
        ToolTraceStatus status,
        long elapsedMillis,
        String resultSummary
) {
}
