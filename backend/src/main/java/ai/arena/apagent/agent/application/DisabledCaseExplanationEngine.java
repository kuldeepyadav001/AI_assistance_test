package ai.arena.apagent.agent.application;

import ai.arena.apagent.agent.api.AgentStatusResponse;
import ai.arena.apagent.agent.domain.AgentRun;
import ai.arena.apagent.agent.domain.AgentRunStatus;
import ai.arena.apagent.agent.domain.ExplanationPolicy;
import ai.arena.apagent.cases.domain.InvoiceCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Clock;

@Component
@ConditionalOnProperty(name = "ap-agent.ai.enabled", havingValue = "false", matchIfMissing = true)
public class DisabledCaseExplanationEngine implements CaseExplanationEngine {
    private final Clock clock;
    private final String model;
    private final int maxToolCalls;
    private final int maxToolRounds;
    private final int timeoutSeconds;

    public DisabledCaseExplanationEngine(
            Clock clock,
            @Value("${spring.ai.openai.chat.model:qwen2.5-3b-instruct-q4_k_m}") String model,
            @Value("${ap-agent.ai.max-tool-calls:4}") int maxToolCalls,
            @Value("${ap-agent.ai.max-tool-rounds:3}") int maxToolRounds,
            @Value("${ap-agent.ai.timeout-seconds:30}") int timeoutSeconds
    ) {
        if (maxToolCalls < 1 || maxToolCalls > 12 || maxToolRounds < 1 || maxToolRounds > 5
                || timeoutSeconds < 1 || timeoutSeconds > 120) {
            throw new IllegalArgumentException("AI limits must be bounded: tool calls 1-12, tool rounds 1-5, timeout 1-120 seconds.");
        }
        this.clock = clock;
        this.model = model;
        this.maxToolCalls = maxToolCalls;
        this.maxToolRounds = maxToolRounds;
        this.timeoutSeconds = timeoutSeconds;
    }

    @Override
    public AgentStatusResponse status() {
        return new AgentStatusResponse(false, "llama.cpp via Spring AI OpenAI-compatible API", model,
                maxToolRounds + 1, maxToolCalls, maxToolRounds, timeoutSeconds);
    }

    @Override
    public AgentRun explain(InvoiceCase invoiceCase, String actor) {
        return new AgentRun(clock.instant(), actor, AgentRunStatus.DISABLED, "llama.cpp via Spring AI OpenAI-compatible API", model,
                null, null, null, ExplanationPolicy.nextStepFor(invoiceCase.status()), 0, 0, null,
                "AI_DISABLED", "Local Qwen is not active for this run. The AP case and deterministic checks are still available; restart with the Qwen launcher to try again.");
    }
}
