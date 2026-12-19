package ai.arena.apagent.documents;

import org.springframework.http.HttpStatus;

public class PdfExtractionException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public PdfExtractionException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
