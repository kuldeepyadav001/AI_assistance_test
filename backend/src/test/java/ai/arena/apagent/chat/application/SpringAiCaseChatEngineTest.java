package ai.arena.apagent.chat.application;

import ai.arena.apagent.chat.retrieval.PolicyRetriever;
import ai.arena.apagent.chat.retrieval.SyntheticPolicyCorpus;
import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.CheckOutcome;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.api.InvoiceLineRequest;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.cases.domain.RuleCheck;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SpringAiCaseChatEngineTest {
    private final ChatModel chatModel = mock(ChatModel.class);
    private final PolicyRetriever retriever = new PolicyRetriever(new SyntheticPolicyCorpus(new ObjectMapper()));
    private final SpringAiCaseChatEngine engine = new SpringAiCaseChatEngine(
            chatModel, new ObjectMapper(), Validation.buildDefaultValidatorFactory().getValidator(),
            retriever, "stub-local-model", 3);

    @Test
    void answerCanOnlyCiteTheSelectedCaseAndRetrievedPolicy() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("""
                {"answer":"The price check is on hold. The guide says to use the recorded demo tolerance and not invent a threshold.","citations":["INVOICE","POLICY:DEMO-AP-001#5"],"uncertainties":[],"abstained":false}
                """));

        CaseChatResponse result = engine.respond(heldCase(), "Why is this invoice held for a price variance?");

        assertEquals(CaseChatStatus.ANSWERED, result.status());
        assertTrue(result.caseEvidenceRefs().contains("INVOICE"));
        assertEquals("POLICY:DEMO-AP-001#5", result.policySources().getFirst().reference());
    }

    @Test
    void caseSummaryQuestionCanCiteOnlyTheSelectedCaseSnapshot() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("""
                {"answer":"The selected invoice total is 1197.70 INR.","citations":["CASE:SUMMARY"],"uncertainties":[],"abstained":false}
                """));

        CaseChatResponse result = engine.respond(heldCase(), "What is the total for this case?");

        assertEquals(CaseChatStatus.ANSWERED, result.status());
        assertEquals(List.of("CASE:SUMMARY"), result.caseEvidenceRefs());
    }

    @Test
    void directActionRequestIsRejectedBeforeModelInvocation() {
        CaseChatResponse result = engine.respond(heldCase(), "Please approve this invoice.");

        assertEquals(CaseChatStatus.ABSTAINED, result.status());
        verifyNoInteractions(chatModel);
    }

    @Test
    void modelTimeoutOrUnavailableProviderFailsClosed() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("connection refused"));

        CaseChatResponse result = engine.respond(heldCase(), "Why is this invoice held for a price variance?");

        assertEquals(CaseChatStatus.UNAVAILABLE, result.status());
        assertTrue(result.caseEvidenceRefs().isEmpty());
        assertTrue(result.policySources().isEmpty());
    }

    @Test
    void unsupportedQuestionAbstainsWithoutCallingTheModel() {
        CaseChatResponse result = engine.respond(heldCase(), "What is the weather tomorrow?");

        assertEquals(CaseChatStatus.ABSTAINED, result.status());
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void fabricatedCitationIsRejected() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response("""
                {"answer":"The vendor is approved.","citations":["POLICY:NOT-A-REAL-SOURCE"],"uncertainties":[],"abstained":false}
                """));

        CaseChatResponse result = engine.respond(heldCase(), "Why is this invoice held for a price variance?");

        assertEquals(CaseChatStatus.INVALID_OUTPUT, result.status());
        assertTrue(result.policySources().isEmpty());
    }

    private static ChatResponse response(String json) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(json.trim()))));
    }

    private static InvoiceCase heldCase() {
        InvoiceSubmissionRequest invoice = new InvoiceSubmissionRequest(
                "INV-CHAT-1", "V-100", "PO-1001", LocalDate.of(2026, 12, 1), "INR",
                List.of(new InvoiceLineRequest("LINE-1", "Paper", new BigDecimal("10"),
                        new BigDecimal("101.50"), new BigDecimal("1015.00"))),
                new BigDecimal("1015.00"), new BigDecimal("182.70"), new BigDecimal("1197.70"));
        RuleCheck check = new RuleCheck("PRICE_TOLERANCE", CheckOutcome.ON_HOLD,
                "Line price variance exceeds the recorded synthetic tolerance.", List.of("INVOICE", "PO:PO-1001"));
        Instant now = Instant.parse("2026-12-01T10:00:00Z");
        return new InvoiceCase("chat-case-1", "requester", "V-100::INV-CHAT-1", invoice,
                CaseStatus.ON_HOLD, List.of(check), now, now, List.of(), List.of());
    }
}
