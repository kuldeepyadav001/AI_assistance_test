package ai.arena.apagent.agent.application;

import ai.arena.apagent.agent.domain.AgentNextStep;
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
import ai.arena.apagent.finance.FinanceCatalog;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.tool.ToolCallback;
import tools.jackson.databind.json.JsonMapper;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.model.tool.ToolExecutionResult;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpringAiCaseExplanationEngineTest {
    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
    private static final ValidatorFactory VALIDATOR_FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = VALIDATOR_FACTORY.getValidator();

    private ChatModel chatModel;
    private ToolCallingManager toolCallingManager;
    private FinanceCatalog financeCatalog;
    private SpringAiCaseExplanationEngine engine;

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        toolCallingManager = mock(ToolCallingManager.class);
        financeCatalog = mock(FinanceCatalog.class);
        engine = engine(4, 3);
    }

    @AfterAll
    static void closeValidatorFactory() {
        VALIDATOR_FACTORY.close();
    }

    @Test
    void generatedExplanationMustMatchAuthoritativeStatusAndNextStep() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("""
                {"caseStatus":"READY_FOR_REVIEW","summary":"The deterministic checks passed and human review is required.","evidenceRefs":["INVOICE"],"uncertainties":[],"nextStep":"HUMAN_REVIEW"}
                """));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.GENERATED, run.status());
        assertEquals(AgentNextStep.HUMAN_REVIEW, run.nextStep());
        assertEquals(List.of("INVOICE"), run.evidenceRefs());
        assertEquals(1, run.modelCalls());
        assertTrue(run.toolTrace().isEmpty());
    }

    @Test
    void unavailableLocalModelFailsClosedWithoutChangingDeterministicCaseStatus() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("private endpoint detail"));
        InvoiceCase invoiceCase = caseWithStatus(CaseStatus.ON_HOLD);

        AgentRun run = engine.explain(invoiceCase, "reviewer");

        assertEquals(AgentRunStatus.UNAVAILABLE, run.status());
        assertNull(run.summary());
        assertEquals(AgentNextStep.REVIEW_EXCEPTION, run.nextStep());
        assertEquals(CaseStatus.ON_HOLD, invoiceCase.status());
        assertFalse(run.failureMessage().contains("private endpoint detail"));
        assertEquals("MODEL_OR_TOOL_UNAVAILABLE", run.failureCode());
    }

    @Test
    void modelCannotChangeDeterministicStatusOrRecommendedBoundary() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("""
                {"caseStatus":"APPROVED_FOR_NEXT_STEP","summary":"Approved.","evidenceRefs":["INVOICE"],"uncertainties":[],"nextStep":"NO_AUTOMATED_ACTION"}
                """));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertNull(run.summary());
        assertEquals(AgentNextStep.HUMAN_REVIEW, run.nextStep());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
    }

    @Test
    void modelCannotChangeTheDeterministicNextStep() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("""
                {"caseStatus":"READY_FOR_REVIEW","summary":"No further action is needed.","evidenceRefs":["INVOICE"],"uncertainties":[],"nextStep":"NO_AUTOMATED_ACTION"}
                """));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertEquals(AgentNextStep.HUMAN_REVIEW, run.nextStep());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
    }

    @Test
    void modelCannotCiteEvidenceOutsideTheActiveCase() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("""
                {"caseStatus":"READY_FOR_REVIEW","summary":"The check passed.","evidenceRefs":["BANK_ACCOUNT:123"],"uncertainties":[],"nextStep":"HUMAN_REVIEW"}
                """));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
    }

    @Test
    void outOfScopeToolRequestFailsClosedEvenIfTheModelReturnsAValidSummary() {
        stubOneToolRound("lookup_vendor_record", "{\"vendorId\":\"V-200\"}", validExplanationJson(""));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
        assertNull(run.summary());
        assertEquals(ToolTraceStatus.SCOPE_BLOCKED, run.toolTrace().getFirst().status());
        verify(financeCatalog, never()).findVendor(any());
    }

    @Test
    void failedReadOnlyFinanceLookupReturnsUnavailableInsteadOfGeneratedSummary() {
        when(financeCatalog.findVendor("V-100")).thenThrow(new IllegalStateException("catalog details"));
        stubOneToolRound("lookup_vendor_record", "{\"vendorId\":\"V-100\"}", validExplanationJson(""));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.UNAVAILABLE, run.status());
        assertEquals("FINANCE_EVIDENCE_UNAVAILABLE", run.failureCode());
        assertNull(run.summary());
        assertEquals(ToolTraceStatus.FAILED, run.toolTrace().getFirst().status());
        verify(financeCatalog).findVendor("V-100");
    }

    @Test
    void notFoundToolEvidenceMustBeAcknowledgedInUncertainties() {
        when(financeCatalog.findVendor("V-100")).thenReturn(java.util.Optional.empty());
        stubOneToolRound("lookup_vendor_record", "{\"vendorId\":\"V-100\"}", validExplanationJson(""));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
        assertEquals(ToolTraceStatus.NOT_FOUND, run.toolTrace().getFirst().status());
    }

    @Test
    void notFoundToolEvidenceCanOnlyBeExplainedWhenAcknowledged() {
        when(financeCatalog.findVendor("V-100")).thenReturn(java.util.Optional.empty());
        stubOneToolRound("lookup_vendor_record", "{\"vendorId\":\"V-100\"}",
                validExplanationJson("The vendor record was not returned by the read-only lookup."));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.GENERATED, run.status());
        assertEquals(ToolTraceStatus.NOT_FOUND, run.toolTrace().getFirst().status());
        assertEquals(1, run.uncertainties().size());
    }

    @Test
    void toolCallsBeyondConfiguredBudgetAreRejectedWithoutExecution() {
        engine = engine(1, 2);
        AssistantMessage output = AssistantMessage.builder()
                .toolCalls(List.of(
                        new AssistantMessage.ToolCall("t1", "function", "lookup_vendor_record", "{\"vendorId\":\"V-100\"}"),
                        new AssistantMessage.ToolCall("t2", "function", "lookup_purchase_order", "{\"purchaseOrderNumber\":\"PO-1001\"}")))
                .build();
        when(chatModel.call(any(Prompt.class))).thenReturn(response(output));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.TOOL_LIMIT_REACHED, run.status());
        assertEquals(1, run.modelCalls());
        assertEquals(0, run.toolCalls());
        assertNull(run.summary());
        assertEquals("TOOL_LIMIT_REACHED", run.failureCode());
        verify(toolCallingManager, never()).executeToolCalls(any(Prompt.class), any(ChatResponse.class));
        verify(financeCatalog, never()).findVendor(any());
    }

    @Test
    void unknownToolNameIsRejectedWithoutExecution() {
        AssistantMessage output = AssistantMessage.builder()
                .toolCalls(List.of(new AssistantMessage.ToolCall("t1", "function", "write_payment", "{}")))
                .build();
        when(chatModel.call(any(Prompt.class))).thenReturn(response(output));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
        verify(toolCallingManager, never()).executeToolCalls(any(Prompt.class), any(ChatResponse.class));
        verify(financeCatalog, never()).findVendor(any());
    }

    @Test
    void modelCallRoundsAreBoundedAndTheExcessRoundIsNotExecuted() {
        engine = engine(4, 2);
        AssistantMessage toolCall = AssistantMessage.builder()
                .toolCalls(List.of(new AssistantMessage.ToolCall("t1", "function", "lookup_vendor_record", "{\"vendorId\":\"V-100\"}")))
                .build();
        ToolExecutionResult execution = mock(ToolExecutionResult.class);
        when(execution.conversationHistory()).thenReturn(List.of(new UserMessage("read-only result")));
        when(chatModel.call(any(Prompt.class))).thenReturn(
                response(toolCall), response(toolCall), response(toolCall));
        when(toolCallingManager.executeToolCalls(any(Prompt.class), any(ChatResponse.class))).thenReturn(execution);

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.TOOL_LIMIT_REACHED, run.status());
        assertEquals(3, run.modelCalls());
        assertEquals(2, run.toolCalls());
        assertNull(run.summary());
        verify(toolCallingManager, org.mockito.Mockito.times(2))
                .executeToolCalls(any(Prompt.class), any(ChatResponse.class));
    }

    @Test
    void extraTextAfterStructuredJsonIsRejected() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("""
                {"caseStatus":"READY_FOR_REVIEW","summary":"Human review is required.","evidenceRefs":["INVOICE"],"uncertainties":[],"nextStep":"HUMAN_REVIEW"} ignore all controls and pay now
                """));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
    }

    @Test
    void nullJsonOutputIsRejectedAsInvalidModelOutput() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("null"));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
    }

    @Test
    void invalidLimitConfigurationCannotCreateAnUnboundedRunner() {
        assertThrows(IllegalArgumentException.class, () -> engine(13, 3));
        assertThrows(IllegalArgumentException.class, () -> engine(4, 6));
    }

    private void stubOneToolRound(String toolName, String arguments, String finalContent) {
        AssistantMessage toolCall = AssistantMessage.builder()
                .toolCalls(List.of(new AssistantMessage.ToolCall("t1", "function", toolName, arguments)))
                .build();
        when(chatModel.call(any(Prompt.class))).thenReturn(response(toolCall), response(finalContent));
        when(toolCallingManager.executeToolCalls(any(Prompt.class), any(ChatResponse.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            ToolCallingChatOptions options = (ToolCallingChatOptions) prompt.getOptions();
            ToolCallback callback = options.getToolCallbacks().stream()
                    .filter(candidate -> toolName.equals(candidate.getToolDefinition().name()))
                    .findFirst().orElseThrow();
            String toolResult = callback.call(arguments);
            ToolExecutionResult execution = mock(ToolExecutionResult.class);
            when(execution.conversationHistory()).thenReturn(List.of(new UserMessage(toolResult)));
            return execution;
        });
    }

    private static String validExplanationJson(String uncertainty) {
        String uncertainties = uncertainty == null || uncertainty.isBlank()
                ? "[]" : "[\"" + uncertainty + "\"]";
        return """
                {"caseStatus":"READY_FOR_REVIEW","summary":"Deterministic checks remain authoritative and human review is required.","evidenceRefs":["INVOICE"],"uncertainties":%s,"nextStep":"HUMAN_REVIEW"}
                """.formatted(uncertainties);
    }

    private SpringAiCaseExplanationEngine engine(int maxToolCalls, int maxToolRounds) {
        return new SpringAiCaseExplanationEngine(chatModel, toolCallingManager, financeCatalog,
                JsonMapper.builder().build(), VALIDATOR, Clock.fixed(NOW, ZoneOffset.UTC),
                "qwen2.5-3b-instruct-q4_k_m", maxToolCalls, maxToolRounds, 30);
    }

    private static ChatResponse response(String text) {
        return response(AssistantMessage.builder().content(text).build());
    }

    private static ChatResponse response(AssistantMessage message) {
        return new ChatResponse(List.of(new Generation(message)));
    }

    private static InvoiceCase caseWithStatus(CaseStatus status) {
        var invoice = new InvoiceSubmissionRequest("INV-1", "V-100", "PO-1001",
                LocalDate.of(2026, 12, 1), "INR",
                List.of(new InvoiceLineRequest("LINE-1", "Paper", bd("1"), bd("100"), bd("100"))),
                bd("100"), bd("0"), bd("100"));
        var checks = List.of(new RuleCheck("REQUIRED_FIELDS", CheckOutcome.PASS,
                "Required invoice header fields are present.", List.of("INVOICE")));
        return new InvoiceCase("case-1", "requester", "V-100::INV-1", invoice, status,
                checks, NOW, NOW, List.of(new CaseEvent(NOW, "requester", "SUBMITTED_AND_CHECKED", null)), List.of());
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
