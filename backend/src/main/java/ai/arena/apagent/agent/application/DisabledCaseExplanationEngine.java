package ai.arena.apagent.agent.application;

import ai.arena.apagent.agent.api.AgentStatusResponse;
import ai.arena.apagent.agent.domain.AgentRun;
import ai.arena.apagent.agent.domain.AgentRunStatus;
import ai.arena.apagent.cases.domain.InvoiceCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;

@Component
@ConditionalOnProperty(name = "ap-agent.ai.enabled", havingValue = "false", matchIfMissing = true)
public class DisabledCaseExplanationEngine implements CaseExplanationEngine {
    private final Clock clock;
    private final String model;
    private final int timeoutSeconds;

    public DisabledCaseExplanationEngine(
            Clock clock,
            @Value("${spring.ai.openai.chat.model:qwen2.5-3b-instruct-q4_k_m}") String model,
            @Value("${ap-agent.ai.timeout-seconds:30}") int timeoutSeconds
    ) {
        if (timeoutSeconds < 1 || timeoutSeconds > 120) {
            throw new IllegalArgumentException("AI timeout must be between 1 and 120 seconds.");
        }
        this.clock = clock;
        this.model = model;
        this.timeoutSeconds = timeoutSeconds;
    }

    @Override
    public AgentStatusResponse status() {
        return new AgentStatusResponse(false, "llama.cpp via Spring AI OpenAI-compatible API", model,
                1, 0, 0, timeoutSeconds);
    }

    @Override
    public AgentRun explain(InvoiceCase invoiceCase, String actor) {
        return new AgentRun(clock.instant(), actor, AgentRunStatus.DISABLED,
                "llama.cpp via Spring AI OpenAI-compatible API", model,
                null, DeterministicCaseExplanation.summaryFor(invoiceCase),
                DeterministicCaseExplanation.evidenceReferences(invoiceCase), List.of(),
                DeterministicCaseExplanation.nextStepFor(invoiceCase),
                0, 0, List.of(), "AI_DISABLED",
                "Optional AI wording is not active for this run. The rule-based explanation and checks remain available.");
    }
}
