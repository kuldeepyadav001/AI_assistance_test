package ai.arena.apagent.chat.retrieval;

public record PolicyPassage(
        String reference,
        String title,
        String section,
        String sourceVersion,
        String effectiveDate,
        String validThrough,
        String text
) {
    public PolicyPassage(String reference, String title, String section, String sourceVersion,
                         String effectiveDate, String text) {
        this(reference, title, section, sourceVersion, effectiveDate, null, text);
    }
}
