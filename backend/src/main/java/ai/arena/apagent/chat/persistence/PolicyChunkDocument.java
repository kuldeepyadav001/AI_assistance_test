package ai.arena.apagent.chat.persistence;

import ai.arena.apagent.chat.retrieval.PolicyPassage;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

@Document(collection = "ap_policy_chunks")
public record PolicyChunkDocument(
        @Id String id,
        String reference,
        String title,
        String section,
        String sourceVersion,
        String effectiveDate,
        String validThrough,
        String text,
        List<Double> embedding,
        String embeddingModel,
        Instant embeddedAt
) {
    public PolicyChunkDocument {
        embedding = embedding == null ? List.of() : List.copyOf(embedding);
    }

    public static PolicyChunkDocument from(PolicyPassage passage) {
        return new PolicyChunkDocument(id(passage), passage.reference(), passage.title(), passage.section(),
                passage.sourceVersion(), passage.effectiveDate(), passage.validThrough(), passage.text(),
                List.of(), null, null);
    }

    public static String id(PolicyPassage passage) {
        return passage.sourceVersion() + "::" + passage.reference();
    }

    public boolean matches(PolicyPassage passage) {
        return reference.equals(passage.reference()) && title.equals(passage.title())
                && section.equals(passage.section()) && sourceVersion.equals(passage.sourceVersion())
                && effectiveDate.equals(passage.effectiveDate()) && equalNullable(validThrough, passage.validThrough())
                && text.equals(passage.text());
    }

    public PolicyPassage toPassage() {
        return new PolicyPassage(reference, title, section, sourceVersion, effectiveDate, validThrough, text);
    }

    public PolicyChunkDocument withEmbedding(List<Double> vector, String modelName, Instant at) {
        return new PolicyChunkDocument(id, reference, title, section, sourceVersion, effectiveDate, validThrough,
                text, vector, modelName, at);
    }

    private static boolean equalNullable(String left, String right) {
        return left == null ? right == null : left.equals(right);
    }
}
