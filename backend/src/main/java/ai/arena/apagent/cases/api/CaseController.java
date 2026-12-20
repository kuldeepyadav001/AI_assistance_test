package ai.arena.apagent.cases.api;

import ai.arena.apagent.cases.application.InvoiceTriageService;
import ai.arena.apagent.cases.domain.InvoiceCase;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/cases")
public class CaseController {
    private final InvoiceTriageService service;

    public CaseController(InvoiceTriageService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('REQUESTER')")
    public InvoiceCase submit(
            @Valid @RequestBody InvoiceSubmissionRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            Authentication authentication
    ) {
        return service.submit(authentication.getName(), request, idempotencyKey);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('REQUESTER', 'REVIEWER')")
    public List<InvoiceCase> list(Authentication authentication) {
        return service.listFor(authentication.getName(), isReviewer(authentication));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('REQUESTER', 'REVIEWER')")
    public InvoiceCase get(@PathVariable String id, Authentication authentication) {
        return service.getFor(id, authentication.getName(), isReviewer(authentication));
    }

    @PostMapping("/{id}/review")
    @PreAuthorize("hasRole('REVIEWER')")
    public InvoiceCase review(
            @PathVariable String id,
            @Valid @RequestBody ReviewRequest request,
            Authentication authentication
    ) {
        return service.review(id, authentication.getName(), request);
    }

    private static boolean isReviewer(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_REVIEWER".equals(authority.getAuthority()));
    }
}
