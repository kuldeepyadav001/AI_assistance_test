package ai.arena.apagent.agent.application;

public class AgentOutputValidationException extends RuntimeException {
    public AgentOutputValidationException(String message) {
        super(message);
    }
}

class AgentToolLimitException extends RuntimeException {
    AgentToolLimitException(String message) {
        super(message);
    }
}

class AgentToolUnavailableException extends RuntimeException {
    AgentToolUnavailableException(String message) {
        super(message);
    }
}
