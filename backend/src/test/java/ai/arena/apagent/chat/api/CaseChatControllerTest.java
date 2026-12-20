package ai.arena.apagent.chat.api;

import ai.arena.apagent.chat.application.CaseChatEngine;
import ai.arena.apagent.chat.application.CaseChatResponse;
import ai.arena.apagent.chat.application.CaseChatStatus;
import ai.arena.apagent.cases.domain.CaseNotFoundException;
import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.application.InvoiceTriageService;
import ai.arena.apagent.cases.domain.WorkflowConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CaseChatControllerTest {
    private final CaseChatEngine engine = mock(CaseChatEngine.class);
    private final InvoiceTriageService service = mock(InvoiceTriageService.class);
    private final CaseChatController controller = new CaseChatController(engine, service);

    @Test
    void requesterChatLoadsOnlyOwnedCaseBeforeCallingEngine() {
        InvoiceCase invoiceCase = minimalCase();
        var authentication = new UsernamePasswordAuthenticationToken("requester", "n/a",
                List.of(new SimpleGrantedAuthority("ROLE_REQUESTER")));
        when(service.getFor("case-id", "requester", false)).thenReturn(invoiceCase);
        when(engine.respond(invoiceCase, "Why is this held?")).thenReturn(new CaseChatResponse(
                CaseChatStatus.ABSTAINED, "Not enough information.", List.of(), List.of(), List.of("Review manually.")));

        CaseChatResponse response = controller.chat("case-id", new CaseChatRequest("Why is this held?"), authentication);

        assertEquals(CaseChatStatus.ABSTAINED, response.status());
        verify(service).getFor("case-id", "requester", false);
        verify(engine).respond(invoiceCase, "Why is this held?");
    }

    @Test
    void chatNeverCallsModelWhenOwnerScopedLookupFails() {
        var authentication = new UsernamePasswordAuthenticationToken("requester", "n/a",
                List.of(new SimpleGrantedAuthority("ROLE_REQUESTER")));
        when(service.getFor("case-id", "requester", false)).thenThrow(new CaseNotFoundException("case-id"));

        assertThrows(CaseNotFoundException.class, () -> controller.chat(
                "case-id", new CaseChatRequest("Tell me about the case."), authentication));

        verify(engine, never()).respond(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void expectedWorkflowErrorsAreNotHiddenAsModelFailures() {
        var authentication = new UsernamePasswordAuthenticationToken("reviewer", "n/a",
                List.of(new SimpleGrantedAuthority("ROLE_REVIEWER")));
        when(service.getFor("case-id", "reviewer", true)).thenThrow(new WorkflowConflictException("Retry the read."));

        assertThrows(WorkflowConflictException.class, () -> controller.chat(
                "case-id", new CaseChatRequest("Tell me about the case."), authentication));
    }

    private static InvoiceCase minimalCase() {
        Instant now = Instant.parse("2026-12-01T10:00:00Z");
        return new InvoiceCase("case-id", "requester", "V::INV", null, CaseStatus.ON_HOLD,
                List.of(), now, now, List.of(), List.of());
    }
}
