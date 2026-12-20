package ai.arena.apagent.documents;

import ai.arena.apagent.cases.application.InvoiceTriageService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class CaseDocumentController {
    private final InvoiceTriageService caseService;
    private final SyntheticPdfTextExtractor pdfTextExtractor;

    public CaseDocumentController(InvoiceTriageService caseService, SyntheticPdfTextExtractor pdfTextExtractor) {
        this.caseService = caseService;
        this.pdfTextExtractor = pdfTextExtractor;
    }

    @PostMapping(value = "/api/cases/{id}/pdf-text", consumes = "multipart/form-data")
    @PreAuthorize("hasAnyRole('REQUESTER', 'REVIEWER')")
    public PdfTextExtractionResponse extractPdfText(
            @PathVariable String id,
            @RequestPart("file") MultipartFile file,
            Authentication authentication
    ) {
        boolean reviewer = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_REVIEWER".equals(authority.getAuthority()));
        caseService.getFor(id, authentication.getName(), reviewer);
        return pdfTextExtractor.extract(file);
    }
}
