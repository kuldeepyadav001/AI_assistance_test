package ai.arena.apagent.chat.api;

import ai.arena.apagent.chat.application.CaseChatEngine;
import ai.arena.apagent.chat.application.CaseChatResponse;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.application.InvoiceTriageService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CaseChatController {
    private final CaseChatEngine chatEngine;
    private final InvoiceTriageService caseService;

    public CaseChatController(CaseChatEngine chatEngine, InvoiceTriageService caseService) {
        this.chatEngine = chatEngine;
        this.caseService = caseService;
    }

    @PostMapping("/api/cases/{id}/chat")
    @PreAuthorize("hasAnyRole('REQUESTER', 'REVIEWER')")
    public CaseChatResponse chat(
            @PathVariable String id,
            @Valid @RequestBody CaseChatRequest request,
            Authentication authentication
    ) {
        boolean reviewer = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_REVIEWER".equals(authority.getAuthority()));
        InvoiceCase invoiceCase = caseService.getFor(id, authentication.getName(), reviewer);
        return chatEngine.respond(invoiceCase, request.question().trim());
    }
}
