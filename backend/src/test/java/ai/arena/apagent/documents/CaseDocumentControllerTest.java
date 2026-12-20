package ai.arena.apagent.documents;

import ai.arena.apagent.cases.domain.CaseNotFoundException;
import ai.arena.apagent.cases.application.InvoiceTriageService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CaseDocumentControllerTest {
    private final InvoiceTriageService caseService = mock(InvoiceTriageService.class);
    private final SyntheticPdfTextExtractor extractor = mock(SyntheticPdfTextExtractor.class);
    private final CaseDocumentController controller = new CaseDocumentController(caseService, extractor);

    @Test
    void ownerScopedLookupHappensBeforeDocumentParsing() {
        var authentication = new UsernamePasswordAuthenticationToken("requester", "n/a",
                List.of(new SimpleGrantedAuthority("ROLE_REQUESTER")));
        when(caseService.getFor("other-owner-case", "requester", false))
                .thenThrow(new CaseNotFoundException("other-owner-case"));
        var file = new MockMultipartFile("file", "malicious.pdf", "application/pdf", new byte[]{1, 2, 3});

        assertThrows(CaseNotFoundException.class, () -> controller.extractPdfText("other-owner-case", file, authentication));

        verify(extractor, never()).extract(any(MultipartFile.class));
    }
}
