package ai.arena.apagent.chat.retrieval;

public record PolicyCitation(
        String reference,
        String title,
        String section,
        String sourceVersion,
        String effectiveDate,
        String validThrough
) {
    public static PolicyCitation from(PolicyPassage passage) {
        return new PolicyCitation(passage.reference(), passage.title(), passage.section(),
                passage.sourceVersion(), passage.effectiveDate(), passage.validThrough());
    }
}
