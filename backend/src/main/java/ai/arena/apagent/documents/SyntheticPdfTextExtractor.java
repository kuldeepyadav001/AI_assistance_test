package ai.arena.apagent.documents;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.Writer;
import java.util.Locale;

/** Bounded, in-memory text extraction for a small synthetic PDF sample; never runs or stores document content. */
@Service
public class SyntheticPdfTextExtractor {
    public static final long MAX_UPLOAD_BYTES = 2_000_000;
    public static final int MAX_PAGES = 5;
    public static final int MAX_TEXT_CHARACTERS = 25_000;
    private static final String NOTICE = "Preview only. Text is untrusted, is not stored or sent to AI, and does not change case status or checks. Use synthetic documents only.";

    public PdfTextExtractionResponse extract(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new PdfExtractionException(HttpStatus.BAD_REQUEST, "PDF_REQUIRED", "Choose a non-empty PDF file.");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new PdfExtractionException(HttpStatus.PAYLOAD_TOO_LARGE, "PDF_TOO_LARGE",
                    "This demo accepts PDF files up to 2,000,000 bytes.");
        }
        String filename = file.getOriginalFilename();
        String contentType = file.getContentType();
        boolean pdfFilename = filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".pdf");
        boolean pdfContentType = contentType == null || contentType.isBlank()
                || "application/pdf".equalsIgnoreCase(contentType)
                || "application/octet-stream".equalsIgnoreCase(contentType);
        if (!pdfFilename || !pdfContentType) {
            throw new PdfExtractionException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "PDF_UNSUPPORTED_TYPE",
                    "Upload a file with a .pdf filename and application/pdf content type.");
        }

        final byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw new PdfExtractionException(HttpStatus.BAD_REQUEST, "PDF_READ_FAILED", "The uploaded PDF could not be read.");
        }
        if (!hasPdfHeader(bytes)) {
            throw new PdfExtractionException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "PDF_INVALID_HEADER",
                    "The uploaded file does not have a PDF header.");
        }

        try (PDDocument document = Loader.loadPDF(bytes)) {
            if (document.isEncrypted()) {
                throw new PdfExtractionException(HttpStatus.UNPROCESSABLE_ENTITY, "PDF_ENCRYPTED",
                        "Encrypted PDFs are not supported in this demo.");
            }
            int pageCount = document.getNumberOfPages();
            if (pageCount < 1 || pageCount > MAX_PAGES) {
                throw new PdfExtractionException(HttpStatus.UNPROCESSABLE_ENTITY, "PDF_PAGE_LIMIT",
                        "The demo accepts text PDFs with one to five pages.");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(false);
            LimitedTextWriter writer = new LimitedTextWriter(MAX_TEXT_CHARACTERS);
            stripper.writeText(document, writer);
            String text = sanitize(writer.toString());
            if (text.isBlank()) {
                throw new PdfExtractionException(HttpStatus.UNPROCESSABLE_ENTITY, "PDF_NO_TEXT",
                        "No selectable text was found. Scanned/image-only PDFs and OCR are not supported.");
            }
            return new PdfTextExtractionResponse("EXTRACTED", pageCount, text.length(), text, NOTICE, true);
        } catch (TextLimitExceededException exception) {
            throw new PdfExtractionException(HttpStatus.UNPROCESSABLE_ENTITY, "PDF_TEXT_LIMIT",
                    "Extracted text exceeds the 25,000-character demo limit.");
        } catch (PdfExtractionException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new PdfExtractionException(HttpStatus.UNPROCESSABLE_ENTITY, "PDF_PARSE_FAILED",
                    "The PDF could not be safely parsed. Use a small, unencrypted, text-based sample PDF.");
        }
    }

    private static boolean hasPdfHeader(byte[] bytes) {
        if (bytes.length < 5) return false;
        return bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-';
    }

    private static String sanitize(String value) {
        return value.replace('\u0000', ' ').replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", "").trim();
    }

    private static final class LimitedTextWriter extends Writer {
        private final int maximum;
        private final StringBuilder text = new StringBuilder();

        private LimitedTextWriter(int maximum) {
            this.maximum = maximum;
        }

        @Override
        public void write(char[] buffer, int offset, int length) throws IOException {
            if (length > maximum - text.length()) {
                throw new TextLimitExceededException();
            }
            text.append(buffer, offset, length);
        }

        @Override public void flush() { }
        @Override public void close() { }
        @Override public String toString() { return text.toString(); }
    }

    private static final class TextLimitExceededException extends IOException {
        private TextLimitExceededException() {
            super("PDF text exceeded the configured extraction limit.");
        }
    }
}
