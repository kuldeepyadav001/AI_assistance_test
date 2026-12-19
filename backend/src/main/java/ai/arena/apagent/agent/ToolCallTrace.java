package ai.arena.apagent.agent;

public record ToolCallTrace(
        String toolName,
        ToolTraceStatus status,
        long elapsedMillis,
        String resultSummary
) {
}
