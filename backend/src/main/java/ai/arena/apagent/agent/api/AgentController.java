package ai.arena.apagent.agent.api;

import ai.arena.apagent.agent.application.CaseExplanationEngine;
import ai.arena.apagent.agent.domain.AgentRun;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.application.InvoiceTriageService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AgentController {
    private final CaseExplanationEngine explanationEngine;
    private final InvoiceTriageService caseService;

    public AgentController(CaseExplanationEngine explanationEngine, InvoiceTriageService caseService) {
        this.explanationEngine = explanationEngine;
        this.caseService = caseService;
    }

    @GetMapping("/api/agent/status")
    @PreAuthorize("hasAnyRole('REQUESTER', 'REVIEWER')")
    public AgentStatusResponse status() {
        return explanationEngine.status();
    }

    @PostMapping("/api/cases/{id}/explanation")
    @PreAuthorize("hasAnyRole('REQUESTER', 'REVIEWER')")
    public InvoiceCase explain(@PathVariable String id, Authentication authentication) {
        boolean reviewer = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_REVIEWER".equals(authority.getAuthority()));
        InvoiceCase invoiceCase = caseService.getFor(id, authentication.getName(), reviewer);
        AgentRun run = explanationEngine.explain(invoiceCase, authentication.getName());
        return caseService.recordAgentRun(id, authentication.getName(), reviewer, invoiceCase.status(), run);
    }
}
