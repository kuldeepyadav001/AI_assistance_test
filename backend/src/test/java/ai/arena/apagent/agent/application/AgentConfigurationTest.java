package ai.arena.apagent.agent.application;

import ai.arena.apagent.agent.api.AgentStatusResponse;
import ai.arena.apagent.agent.domain.AgentRun;
import ai.arena.apagent.agent.domain.AgentRunStatus;
import ai.arena.apagent.agent.domain.ToolTraceStatus;
import ai.arena.apagent.cases.domain.CaseEvent;
import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.CheckOutcome;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.api.InvoiceLineRequest;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.cases.domain.RuleCheck;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "ap-agent.ai.enabled=true",
        "spring.ai.model.chat=openai"
})
@ActiveProfiles("test")
class AgentConfigurationTest {
    private static final String TEST_API_KEY = UUID.randomUUID().toString();
    private static final AtomicReference<String> LAST_PATH = new AtomicReference<>();
    private static final AtomicReference<String> LAST_AUTHORIZATION = new AtomicReference<>();
    private static final AtomicReference<String> LAST_BODY = new AtomicReference<>();
    private static final AtomicInteger REQUEST_COUNT = new AtomicInteger();
    private static final ConcurrentLinkedQueue<String> RESPONSES = new ConcurrentLinkedQueue<>();
    private static HttpServer localServer;

    @Autowired
    private CaseExplanationEngine explanationEngine;

    @Autowired
    private ChatModel chatModel;

    @BeforeEach
    void resetStubState() {
        LAST_PATH.set(null);
        LAST_AUTHORIZATION.set(null);
        LAST_BODY.set(null);
        REQUEST_COUNT.set(0);
        RESPONSES.clear();
    }

    @DynamicPropertySource
    static void localLlamaProperties(DynamicPropertyRegistry registry) {
        HttpServer server = localServer();
        registry.add("LLAMA_CPP_BASE_URL", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
        registry.add("LLAMA_CPP_API_KEY", () -> TEST_API_KEY);
    }

    @Test
    void optionalLlamaCppEngineCanBeConstructedWithoutMakingAModelRequest() {
        AgentStatusResponse status = explanationEngine.status();

        assertTrue(status.enabled());
        assertEquals("llama.cpp via Spring AI OpenAI-compatible API", status.provider());
        assertEquals("qwen2.5-3b-instruct-q4_k_m", status.model());
        assertEquals(4, status.maxToolCalls());
        assertEquals(3, status.maxToolRounds());
        assertEquals(30, status.timeoutSeconds());
        assertEquals(0, REQUEST_COUNT.get());
    }

    @Test
    void openAiCompatibleClientSendsBearerToolsToTheLocalV1RouteWithoutToolChoice() {
        var options = OpenAiChatOptions.builder()
                .model("qwen2.5-3b-instruct-q4_k_m")
                .toolCallbacks(List.of(ToolCallbacks.from(new ProbeTool())))
                .maxTokens(32)
                .build();

        ChatResponse response = chatModel.call(new Prompt(List.of(new UserMessage("ping")), options));

        assertEquals("local stub", response.getResult().getOutput().getText());
        assertEquals(1, REQUEST_COUNT.get());
        assertEquals("/v1/chat/completions", LAST_PATH.get());
        assertEquals("Bearer " + TEST_API_KEY, LAST_AUTHORIZATION.get());
        assertTrue(LAST_BODY.get().contains("\"tools\""));
        assertFalse(LAST_BODY.get().contains("\"tool_choice\""));
    }

    @Test
    void cleanMatchIsSummarizedWithoutSendingFinanceToolsToTheLocalModel() {
        RESPONSES.add(plainTextCompletion("The invoice fields and recorded comparisons match the deterministic checks."));

        AgentRun run = explanationEngine.explain(cleanCase(), "requester");

        assertEquals(AgentRunStatus.GENERATED, run.status(), run.failureMessage());
        assertEquals(1, run.modelCalls());
        assertEquals(0, run.toolCalls());
        assertEquals("The invoice fields and recorded comparisons match the deterministic checks.", run.summary());
        assertTrue(run.deterministicSummary().contains("Ready for review"));
        assertTrue(run.toolTrace().isEmpty());
        assertEquals(1, REQUEST_COUNT.get());
        assertFalse(LAST_BODY.get().contains("\"tools\""), LAST_BODY.get());
        assertFalse(LAST_BODY.get().contains("\"tool_choice\""));
    }

    @Test
    void exceptionExplanationCanCompleteABoundedToolRoundTripAndRetainsBackendResults() {
        RESPONSES.add(toolCallCompletion());
        RESPONSES.add(textCompletion());

        AgentRun run = explanationEngine.explain(sampleCase(), "requester");

        assertEquals(AgentRunStatus.GENERATED, run.status(), run.failureMessage());
        assertEquals("qwen2.5-3b-instruct-q4_k_m", run.model());
        assertEquals(2, run.modelCalls());
        assertEquals(1, run.toolCalls());
        assertEquals("The recorded PO check has an exception that still needs attention.", run.summary());
        assertTrue(run.deterministicSummary().contains("PO REFERENCE (on hold)"));
        assertEquals(List.of("INVOICE", "PO:PO-1001"), run.evidenceRefs());
        assertEquals(1, run.toolTrace().size());
        assertEquals(ToolTraceStatus.SUCCEEDED, run.toolTrace().get(0).status());
        assertEquals(2, REQUEST_COUNT.get());
        assertEquals("/v1/chat/completions", LAST_PATH.get());
        assertEquals("Bearer " + TEST_API_KEY, LAST_AUTHORIZATION.get());
        assertTrue(LAST_BODY.get().contains("\"role\":\"tool\""), LAST_BODY.get());
        assertFalse(LAST_BODY.get().contains("\"tool_choice\""));
    }

    @AfterAll
    static void stopLocalServer() {
        if (localServer != null) {
            localServer.stop(0);
        }
    }

    private static synchronized HttpServer localServer() {
        if (localServer != null) {
            return localServer;
        }
        try {
            localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not start local OpenAI-compatible stub", exception);
        }
        localServer.createContext("/v1/chat/completions", exchange -> {
            REQUEST_COUNT.incrementAndGet();
            LAST_PATH.set(exchange.getRequestURI().getRawPath());
            LAST_AUTHORIZATION.set(exchange.getRequestHeaders().getFirst("Authorization"));
            LAST_BODY.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String payload = RESPONSES.poll();
            if (payload == null) {
                payload = localStubCompletion();
            }
            byte[] response = payload.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (var responseBody = exchange.getResponseBody()) {
                responseBody.write(response);
            }
        });
        localServer.start();
        return localServer;
    }

    private static String localStubCompletion() {
        return """
                {"id":"chatcmpl-local-test","object":"chat.completion","created":1,"model":"qwen2.5-3b-instruct-q4_k_m","choices":[{"index":0,"message":{"role":"assistant","content":"local stub"},"finish_reason":"stop"}]}
                """;
    }

    private static String toolCallCompletion() {
        return """
                {"id":"chatcmpl-local-tool-call","object":"chat.completion","created":1,"model":"qwen2.5-3b-instruct-q4_k_m","choices":[{"index":0,"message":{"role":"assistant","content":null,"tool_calls":[{"id":"call-vendor-1","type":"function","function":{"name":"lookup_vendor_record","arguments":%s}}]},"finish_reason":"tool_calls"}]}
                """.formatted(jsonQuote("{\"vendorId\":\"V-100\"}"));
    }

    private static String textCompletion() {
        return plainTextCompletion("The recorded PO check has an exception that still needs attention.");
    }

    private static String plainTextCompletion(String answer) {
        return """
                {"id":"chatcmpl-local-final","object":"chat.completion","created":1,"model":"qwen2.5-3b-instruct-q4_k_m","choices":[{"index":0,"message":{"role":"assistant","content":%s},"finish_reason":"stop"}]}
                """.formatted(jsonQuote(answer));
    }

    private static String jsonQuote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }

    private static InvoiceCase sampleCase() {
        Instant now = Instant.parse("2026-12-08T00:00:00Z");
        InvoiceSubmissionRequest invoice = sampleInvoice();
        RuleCheck check = new RuleCheck("PO_REFERENCE", CheckOutcome.ON_HOLD,
                "PO vendor does not match the invoice vendor.", List.of("INVOICE", "PO:PO-1001"));
        return new InvoiceCase("case-local-stub", "requester", "V-100::INV-LOCAL-1", invoice,
                CaseStatus.ON_HOLD, List.of(check), now, now,
                List.of(new CaseEvent(now, "requester", "SUBMITTED_AND_CHECKED", null)), List.of());
    }

    private static InvoiceCase cleanCase() {
        Instant now = Instant.parse("2026-12-08T00:00:00Z");
        RuleCheck check = new RuleCheck("REQUIRED_FIELDS", CheckOutcome.PASS,
                "Required invoice header fields are present.", List.of("INVOICE"));
        return new InvoiceCase("case-local-clean", "requester", "V-100::INV-LOCAL-1", sampleInvoice(),
                CaseStatus.READY_FOR_REVIEW, List.of(check), now, now,
                List.of(new CaseEvent(now, "requester", "SUBMITTED_AND_CHECKED", null)), List.of());
    }

    private static InvoiceSubmissionRequest sampleInvoice() {
        return new InvoiceSubmissionRequest(
                "INV-LOCAL-1", "V-100", "PO-1001", LocalDate.of(2026, 12, 8), "INR",
                List.of(new InvoiceLineRequest("LINE-1", "Paper", new BigDecimal("1"),
                        new BigDecimal("100"), new BigDecimal("100"))),
                new BigDecimal("100"), BigDecimal.ZERO, new BigDecimal("100"));
    }

    private static final class ProbeTool {
        @Tool(description = "A harmless wire-format probe tool.")
        public String probe(@ToolParam(description = "A short probe value") String value) {
            return value;
        }
    }
}
