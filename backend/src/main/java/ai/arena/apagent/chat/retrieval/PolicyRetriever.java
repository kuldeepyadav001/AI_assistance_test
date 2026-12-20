package ai.arena.apagent.chat.retrieval;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Small synthetic corpus retriever. Defaults to deterministic lexical search; optionally uses local BGE embeddings. */
@Component
public class PolicyRetriever {
    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "can", "do", "does", "for", "from",
            "how", "i", "in", "is", "it", "me", "my", "of", "on", "or", "please", "show",
            "that", "the", "this", "to", "we", "what", "when", "where", "which", "who", "why", "with",
            "case", "guide", "policy", "section", "synthetic", "demo"
    );

    private final SyntheticPolicyCorpus corpus;
    private final EmbeddingModel embeddingModel;
    private final boolean embeddingEnabled;
    private final double minimumSimilarity;
    private final String embeddingModelName;
    private volatile List<float[]> cachedPassageEmbeddings;

    @Autowired
    public PolicyRetriever(
            SyntheticPolicyCorpus corpus,
            ObjectProvider<EmbeddingModel> embeddingModels,
            @Value("${ap-agent.rag.embedding-enabled:false}") boolean embeddingEnabled,
            @Value("${ap-agent.rag.minimum-similarity:0.55}") double minimumSimilarity,
            @Value("${spring.ai.openai.embedding.model:bge-small-en-v1.5-q8_0}") String embeddingModelName
    ) {
        this(corpus, embeddingModels.getIfAvailable(), embeddingEnabled, minimumSimilarity, embeddingModelName);
    }

    public PolicyRetriever(SyntheticPolicyCorpus corpus) {
        this(corpus, (EmbeddingModel) null, false, 0.55, "none");
    }

    PolicyRetriever(SyntheticPolicyCorpus corpus, EmbeddingModel embeddingModel, boolean embeddingEnabled, double minimumSimilarity) {
        this(corpus, embeddingModel, embeddingEnabled, minimumSimilarity, "bge-small-en-v1.5-q8_0");
    }

    PolicyRetriever(SyntheticPolicyCorpus corpus, EmbeddingModel embeddingModel, boolean embeddingEnabled,
                    double minimumSimilarity, String embeddingModelName) {
        if (minimumSimilarity < -1 || minimumSimilarity > 1) {
            throw new IllegalArgumentException("RAG minimum similarity must be between -1 and 1.");
        }
        if (embeddingModelName == null || embeddingModelName.isBlank()) {
            throw new IllegalArgumentException("RAG embedding model name must be configured.");
        }
        this.corpus = corpus;
        this.embeddingModel = embeddingModel;
        this.embeddingEnabled = embeddingEnabled;
        this.minimumSimilarity = minimumSimilarity;
        this.embeddingModelName = embeddingModelName;
    }

    public List<PolicyPassage> retrieve(String question, int limit) {
        if (question == null || question.isBlank() || limit < 1) {
            return List.of();
        }
        if (embeddingEnabled) {
            return retrieveByEmbedding(question, limit);
        }
        return retrieveLexically(question, limit);
    }

    private List<PolicyPassage> retrieveLexically(String question, int limit) {
        Set<String> queryTerms = terms(question);
        if (queryTerms.isEmpty()) {
            return List.of();
        }
        return corpus.passages().stream()
                .map(passage -> new ScoredPassage(passage, score(queryTerms, terms(
                        passage.title() + " " + passage.section() + " " + passage.text()))))
                .filter(scored -> scored.lexicalScore() > 0)
                .sorted(Comparator.comparingInt(ScoredPassage::lexicalScore).reversed()
                        .thenComparing(scored -> scored.passage().reference()))
                .limit(limit)
                .map(ScoredPassage::passage)
                .toList();
    }

    private List<PolicyPassage> retrieveByEmbedding(String question, int limit) {
        if (corpus.passages().isEmpty()) {
            return List.of();
        }
        if (embeddingModel == null) {
            throw new IllegalStateException("RAG embeddings are enabled but no local embedding model is configured.");
        }
        float[] queryVector = embeddingModel.embed(question);
        validateVector(queryVector);
        List<float[]> vectors = passageEmbeddings();
        return java.util.stream.IntStream.range(0, corpus.passages().size())
                .mapToObj(index -> new ScoredPassage(corpus.passages().get(index),
                        similarity(queryVector, vectors.get(index))))
                .filter(scored -> scored.similarity() >= minimumSimilarity)
                .sorted(Comparator.comparingDouble(ScoredPassage::similarity).reversed()
                        .thenComparing(scored -> scored.passage().reference()))
                .limit(limit)
                .map(ScoredPassage::passage)
                .toList();
    }

    private List<float[]> passageEmbeddings() {
        List<float[]> current = cachedPassageEmbeddings;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            current = cachedPassageEmbeddings;
            if (current == null) {
                current = corpus.loadEmbeddingsIfComplete(embeddingModelName);
                if (current.isEmpty()) {
                    List<String> documents = corpus.passages().stream()
                            .map(passage -> passage.title() + " " + passage.section() + " " + passage.text())
                            .toList();
                    current = embeddingModel.embed(documents);
                    if (current == null || current.size() != documents.size()) {
                        throw new IllegalStateException("The local embedding model returned an incomplete policy index.");
                    }
                    corpus.saveEmbeddings(current, embeddingModelName);
                }
                if (current.size() != corpus.passages().size()) {
                    throw new IllegalStateException("The stored embedding index does not match the active policy corpus.");
                }
                for (float[] vector : current) {
                    validateVector(vector);
                }
                current = current.stream().map(float[]::clone).toList();
                cachedPassageEmbeddings = current;
            }
        }
        return current;
    }

    private static double similarity(float[] left, float[] right) {
        if (left.length != right.length) {
            throw new IllegalStateException("The policy and question embeddings have different dimensions.");
        }
        double dot = 0;
        double leftNorm = 0;
        double rightNorm = 0;
        for (int index = 0; index < left.length; index++) {
            dot += (double) left[index] * right[index];
            leftNorm += (double) left[index] * left[index];
            rightNorm += (double) right[index] * right[index];
        }
        if (leftNorm == 0 || rightNorm == 0) {
            throw new IllegalStateException("The embedding model returned a zero-length vector.");
        }
        return dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm));
    }

    private static void validateVector(float[] vector) {
        if (vector == null || vector.length == 0) {
            throw new IllegalStateException("The embedding model returned an empty vector.");
        }
        for (float component : vector) {
            if (!Float.isFinite(component)) {
                throw new IllegalStateException("The embedding model returned an invalid vector component.");
            }
        }
    }

    private static int score(Set<String> queryTerms, Set<String> passageTerms) {
        int score = 0;
        for (String term : queryTerms) {
            if (passageTerms.contains(term)) {
                score += 1;
            }
        }
        return score;
    }

    private static Set<String> terms(String value) {
        var tokens = new LinkedHashSet<String>();
        Arrays.stream(value.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
                .map(PolicyRetriever::normalizeTerm)
                .filter(term -> term.length() > 2 && !STOP_WORDS.contains(term))
                .forEach(tokens::add);
        return tokens;
    }

    private static String normalizeTerm(String token) {
        return switch (token) {
            case "held", "holding", "holds" -> "hold";
            case "receipts" -> "receipt";
            case "duplicates" -> "duplicate";
            case "policies" -> "policy";
            default -> token.endsWith("s") && token.length() > 4
                    ? token.substring(0, token.length() - 1)
                    : token;
        };
    }

    private record ScoredPassage(PolicyPassage passage, double similarity, int lexicalScore) {
        private ScoredPassage(PolicyPassage passage, int lexicalScore) {
            this(passage, 0, lexicalScore);
        }

        private ScoredPassage(PolicyPassage passage, double similarity) {
            this(passage, similarity, 0);
        }
    }
}
