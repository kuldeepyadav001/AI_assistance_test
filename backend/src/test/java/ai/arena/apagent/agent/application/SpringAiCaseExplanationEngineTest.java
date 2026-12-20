package ai.arena.apagent.agent.application;

import ai.arena.apagent.agent.domain.AgentNextStep;
import ai.arena.apagent.agent.domain.AgentRun;
import ai.arena.apagent.agent.domain.AgentRunStatus;
import ai.arena.apagent.agent.domain.ToolTraceStatus;
import ai.arena.apagent.cases.api.InvoiceLineRequest;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.cases.domain.CaseEvent;
import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.CheckOutcome;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.domain.RuleCheck;
import ai.arena.apagent.finance.FinanceCatalog;
import ai.arena.apagent.finance.Vendor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.ToolCallback;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpringAiCaseExplanationEngineTest {
    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");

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

    @Test
    void cleanMatchGetsPlainLanguageWordingWithoutOfferingOrCallingFinanceTools() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response(
                "The recorded invoice fields and comparisons match the deterministic checks."));

        InvoiceCase invoiceCase = caseWithStatus(CaseStatus.READY_FOR_REVIEW);
        AgentRun run = engine.explain(invoiceCase, "requester");

        assertEquals(AgentRunStatus.GENERATED, run.status());
        assertEquals("The recorded invoice fields and comparisons match the deterministic checks.", run.summary());
        assertTrue(run.deterministicSummary().contains("Recorded case status: Ready for review."));
        assertTrue(run.deterministicSummary().contains("1 passed, 0 need information, and 0 on hold"));
        assertEquals(List.of("INVOICE", "PO:PO-1001"), run.evidenceRefs());
        assertEquals(AgentNextStep.HUMAN_REVIEW, run.nextStep());
        assertEquals(1, run.modelCalls());
        assertEquals(0, run.toolCalls());
        assertTrue(run.toolTrace().isEmpty());
        assertEquals(CaseStatus.READY_FOR_REVIEW, invoiceCase.status());
        verify(financeCatalog, never()).findVendor(any());
        verify(financeCatalog, never()).findPurchaseOrder(any());

        org.mockito.ArgumentCaptor<Prompt> promptCaptor = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        ToolCallingChatOptions options = (ToolCallingChatOptions) promptCaptor.getValue().getOptions();
        assertTrue(options.getToolCallbacks() == null || options.getToolCallbacks().isEmpty());
    }

    @Test
    void unavailableLocalModelRetainsDeterministicExplanationAndEvidence() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("private endpoint detail"));
        InvoiceCase invoiceCase = caseWithStatus(CaseStatus.ON_HOLD);

        AgentRun run = engine.explain(invoiceCase, "reviewer");

        assertEquals(AgentRunStatus.UNAVAILABLE, run.status());
        assertNull(run.summary());
        assertNotNull(run.deterministicSummary());
        assertTrue(run.deterministicSummary().contains("PO REFERENCE (on hold)"));
        assertEquals(List.of("INVOICE", "PO:PO-1001"), run.evidenceRefs());
        assertEquals(AgentNextStep.REVIEW_EXCEPTION, run.nextStep());
        assertEquals(CaseStatus.ON_HOLD, invoiceCase.status());
        assertFalse(run.failureMessage().contains("private endpoint detail"));
        assertEquals("MODEL_OR_TOOL_UNAVAILABLE", run.failureCode());
    }

    @Test
    void invalidOrDecisionLikeAiWordingFallsBackWithoutLosingTheBackendResult() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("This invoice is approved and ready to pay."));
        InvoiceCase invoiceCase = caseWithStatus(CaseStatus.ON_HOLD);

        AgentRun run = engine.explain(invoiceCase, "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertNull(run.summary());
        assertTrue(run.deterministicSummary().contains("Recorded case status: On hold."));
        assertEquals(AgentNextStep.REVIEW_EXCEPTION, run.nextStep());
        assertEquals(List.of("INVOICE", "PO:PO-1001"), run.evidenceRefs());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
    }

    @Test
    void structuredOutputIsNotAcceptedAsOptionalPlainLanguageWording() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("{\"status\":\"APPROVED\"}"));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertNull(run.summary());
        assertNotNull(run.deterministicSummary());
        assertEquals(AgentNextStep.HUMAN_REVIEW, run.nextStep());
    }

    @Test
    void cleanMatchCannotTriggerAnUnprovidedToolEvenIfTheModelRequestsOne() {
        AssistantMessage output = AssistantMessage.builder()
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                        "t1", "function", "lookup_vendor_record", "{\"vendorId\":\"V-100\"}")))
                .build();
        when(chatModel.call(any(Prompt.class))).thenReturn(response(output));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.READY_FOR_REVIEW), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
        assertNull(run.summary());
        assertNotNull(run.deterministicSummary());
        assertEquals(0, run.toolCalls());
        assertTrue(run.toolTrace().isEmpty());
        verify(toolCallingManager, never()).executeToolCalls(any(Prompt.class), any(ChatResponse.class));
        verify(financeCatalog, never()).findVendor(any());
    }

    @Test
    void exceptionCaseCanUseBoundedCaseScopedReadOnlyLookupWhileKeepingBackendFields() {
        when(financeCatalog.findVendor("V-100"))
                .thenReturn(Optional.of(new Vendor("V-100", "Northstar Office Supply", true)));
        stubOneToolRound("lookup_vendor_record", "{\"vendorId\":\"V-100\"}",
                "The recorded PO check has an exception that still needs attention.");

        InvoiceCase invoiceCase = caseWithStatus(CaseStatus.ON_HOLD);
        AgentRun run = engine.explain(invoiceCase, "requester");

        assertEquals(AgentRunStatus.GENERATED, run.status());
        assertEquals("The recorded PO check has an exception that still needs attention.", run.summary());
        assertTrue(run.deterministicSummary().contains("PO REFERENCE (on hold)"));
        assertEquals(List.of("INVOICE", "PO:PO-1001"), run.evidenceRefs());
        assertEquals(AgentNextStep.REVIEW_EXCEPTION, run.nextStep());
        assertEquals(2, run.modelCalls());
        assertEquals(1, run.toolCalls());
        assertEquals(ToolTraceStatus.SUCCEEDED, run.toolTrace().getFirst().status());
        verify(financeCatalog).findVendor("V-100");
    }

    @Test
    void failedReadOnlyFinanceLookupRetainsDeterministicExplanation() {
        when(financeCatalog.findVendor("V-100")).thenThrow(new IllegalStateException("catalog details"));
        stubOneToolRound("lookup_vendor_record", "{\"vendorId\":\"V-100\"}",
                "The vendor check needs further confirmation.");

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.ON_HOLD), "requester");

        assertEquals(AgentRunStatus.UNAVAILABLE, run.status());
        assertEquals("FINANCE_EVIDENCE_UNAVAILABLE", run.failureCode());
        assertNull(run.summary());
        assertTrue(run.deterministicSummary().contains("PO REFERENCE (on hold)"));
        assertEquals(AgentNextStep.REVIEW_EXCEPTION, run.nextStep());
        assertEquals(ToolTraceStatus.FAILED, run.toolTrace().getFirst().status());
        verify(financeCatalog).findVendor("V-100");
    }

    @Test
    void notFoundLookupUncertaintyIsBackendDerivedAndDoesNotReplaceTheDeterministicResult() {
        when(financeCatalog.findVendor("V-100")).thenReturn(Optional.empty());
        stubOneToolRound("lookup_vendor_record", "{\"vendorId\":\"V-100\"}",
                "The read-only vendor lookup did not find a record.");

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.ON_HOLD), "requester");

        assertEquals(AgentRunStatus.GENERATED, run.status());
        assertNotNull(run.deterministicSummary());
        assertEquals(ToolTraceStatus.NOT_FOUND, run.toolTrace().getFirst().status());
        assertEquals(1, run.uncertainties().size());
        assertTrue(run.uncertainties().getFirst().contains("No vendor record was found"));
    }

    @Test
    void outOfCaseToolRequestIsRejectedWithoutCallingTheFinanceCatalog() {
        stubOneToolRound("lookup_vendor_record", "{\"vendorId\":\"V-999\"}",
                "The vendor check remains unresolved.");

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.ON_HOLD), "requester");

        assertEquals(AgentRunStatus.INVALID_OUTPUT, run.status());
        assertEquals("INVALID_MODEL_OUTPUT", run.failureCode());
        assertNotNull(run.deterministicSummary());
        assertEquals(ToolTraceStatus.SCOPE_BLOCKED, run.toolTrace().getFirst().status());
        verify(financeCatalog, never()).findVendor(any());
    }

    @Test
    void toolCallBudgetIsEnforcedAndFallbackIsPreserved() {
        engine = engine(1, 2);
        AssistantMessage output = AssistantMessage.builder()
                .toolCalls(List.of(
                        new AssistantMessage.ToolCall("t1", "function", "lookup_vendor_record", "{\"vendorId\":\"V-100\"}"),
                        new AssistantMessage.ToolCall("t2", "function", "lookup_purchase_order", "{\"purchaseOrderNumber\":\"PO-1001\"}")))
                .build();
        when(chatModel.call(any(Prompt.class))).thenReturn(response(output));

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.ON_HOLD), "requester");

        assertEquals(AgentRunStatus.TOOL_LIMIT_REACHED, run.status());
        assertEquals(1, run.modelCalls());
        assertEquals(0, run.toolCalls());
        assertNull(run.summary());
        assertNotNull(run.deterministicSummary());
        assertEquals("TOOL_LIMIT_REACHED", run.failureCode());
        verify(toolCallingManager, never()).executeToolCalls(any(Prompt.class), any(ChatResponse.class));
        verify(financeCatalog, never()).findVendor(any());
    }

    @Test
    void modelCallRoundsAreBoundedAndFallbackIsPreserved() {
        engine = engine(4, 1);
        AssistantMessage toolCall = AssistantMessage.builder()
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                        "t1", "function", "lookup_vendor_record", "{\"vendorId\":\"V-100\"}")))
                .build();
        ToolExecutionResult execution = mock(ToolExecutionResult.class);
        when(execution.conversationHistory()).thenReturn(List.of(new UserMessage("read-only result")));
        when(chatModel.call(any(Prompt.class))).thenReturn(response(toolCall), response(toolCall));
        when(toolCallingManager.executeToolCalls(any(Prompt.class), any(ChatResponse.class))).thenReturn(execution);

        AgentRun run = engine.explain(caseWithStatus(CaseStatus.ON_HOLD), "requester");

        assertEquals(AgentRunStatus.TOOL_LIMIT_REACHED, run.status());
        assertEquals(2, run.modelCalls());
        assertEquals(1, run.toolCalls());
        assertNotNull(run.deterministicSummary());
        verify(toolCallingManager, times(1)).executeToolCalls(any(Prompt.class), any(ChatResponse.class));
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

    private SpringAiCaseExplanationEngine engine(int maxToolCalls, int maxToolRounds) {
        return new SpringAiCaseExplanationEngine(chatModel, toolCallingManager, financeCatalog,
                Clock.fixed(NOW, ZoneOffset.UTC), "qwen2.5-3b-instruct-q4_k_m", maxToolCalls, maxToolRounds, 30);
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
        boolean clean = status == CaseStatus.READY_FOR_REVIEW;
        var check = new RuleCheck(clean ? "REQUIRED_FIELDS" : "PO_REFERENCE",
                clean ? CheckOutcome.PASS : CheckOutcome.ON_HOLD,
                clean ? "Required invoice header fields are present."
                        : "PO vendor does not match the invoice vendor.",
                List.of("INVOICE", "PO:PO-1001"));
        return new InvoiceCase("case-1", "requester", "V-100::INV-1", invoice, status,
                List.of(check), NOW, NOW,
                List.of(new CaseEvent(NOW, "requester", "SUBMITTED_AND_CHECKED", null)), List.of());
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
