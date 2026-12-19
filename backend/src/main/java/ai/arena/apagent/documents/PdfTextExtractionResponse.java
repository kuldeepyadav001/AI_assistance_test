package ai.arena.apagent.documents;

public record PdfTextExtractionResponse(
        String status,
        int pageCount,
        int extractedCharacters,
        String text,
        String notice,
        boolean untrusted
) {
}
