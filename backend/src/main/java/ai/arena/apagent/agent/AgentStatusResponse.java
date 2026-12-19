package ai.arena.apagent.agent;

public record AgentStatusResponse(
        boolean enabled,
        String provider,
        String model,
        int maxModelCalls,
        int maxToolCalls,
        int maxToolRounds,
        int timeoutSeconds
) {
}
