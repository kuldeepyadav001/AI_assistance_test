package ai.arena.apagent.agent.domain;

public enum AgentRunStatus {
    GENERATED,
    DISABLED,
    UNAVAILABLE,
    INVALID_OUTPUT,
    TOOL_LIMIT_REACHED,
    STALE_CASE
}
