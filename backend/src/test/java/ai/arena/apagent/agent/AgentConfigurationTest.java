package ai.arena.apagent.agent;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "ap-agent.ai.enabled=true")
@ActiveProfiles("test")
class AgentConfigurationTest {
    @Autowired
    private CaseExplanationEngine explanationEngine;

    @Test
    void optionalOllamaEngineCanBeConstructedWithoutMakingAModelRequest() {
        AgentStatusResponse status = explanationEngine.status();

        assertTrue(status.enabled());
        assertEquals("Ollama via Spring AI", status.provider());
        assertEquals(4, status.maxToolCalls());
        assertEquals(3, status.maxToolRounds());
        assertEquals(30, status.timeoutSeconds());
    }
}
