package ai.arena.apagent.chat.retrieval;

import ai.arena.apagent.chat.persistence.PolicyChunkDocument;
import ai.arena.apagent.chat.persistence.PolicyChunkMongoRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Loads the fictional guide and, in the local profile, persists its versioned chunks and embedding metadata to MongoDB. */
@Component
public class SyntheticPolicyCorpus {
    private static final ZoneId POLICY_ZONE = ZoneId.of("Asia/Kolkata");

    private final List<PolicyPassage> passages;
    private final PolicyChunkMongoRepository repository;
    private final String sourceVersion;

    @Autowired
    public SyntheticPolicyCorpus(
            ObjectMapper objectMapper,
            ObjectProvider<PolicyChunkMongoRepository> repositories,
            Clock clock
    ) {
        this(objectMapper, repositories.getIfAvailable(), clock);
    }

    public SyntheticPolicyCorpus(ObjectMapper objectMapper) {
        this(objectMapper, (PolicyChunkMongoRepository) null, Clock.systemUTC());
    }

    SyntheticPolicyCorpus(ObjectMapper objectMapper, PolicyChunkMongoRepository repository) {
        this(objectMapper, repository, Clock.systemUTC());
    }

    SyntheticPolicyCorpus(ObjectMapper objectMapper, PolicyChunkMongoRepository repository, Clock clock) {
        this.repository = repository;
        List<PolicyPassage> loaded = loadResource(objectMapper);
        if (loaded.stream().map(PolicyPassage::sourceVersion).distinct().count() != 1) {
            throw new IllegalStateException("A synthetic policy index must contain exactly one source version.");
        }
        this.sourceVersion = loaded.getFirst().sourceVersion();

        List<PolicyPassage> persisted = loaded;
        if (repository != null) {
            for (PolicyPassage passage : loaded) {
                String id = PolicyChunkDocument.id(passage);
                Optional<PolicyChunkDocument> existing = repository.findById(id);
                if (existing.isEmpty()) {
                    repository.save(PolicyChunkDocument.from(passage));
                } else if (!existing.get().matches(passage)) {
                    throw new IllegalStateException("Synthetic policy text changed without a source-version update: " + passage.reference());
                }
            }
            List<PolicyChunkDocument> documents = repository.findBySourceVersionOrderByReference(sourceVersion);
            if (documents.size() != loaded.size()) {
                throw new IllegalStateException("The persisted synthetic policy index does not match its checked-in corpus.");
            }
            persisted = documents.stream().map(PolicyChunkDocument::toPassage).toList();
        }
        LocalDate today = LocalDate.now(clock.withZone(POLICY_ZONE));
        this.passages = persisted.stream().filter(passage -> isEffective(passage, today)).toList();
    }

    public List<PolicyPassage> passages() {
        return passages;
    }

    synchronized List<float[]> loadEmbeddingsIfComplete(String embeddingModelName) {
        if (repository == null || embeddingModelName == null || embeddingModelName.isBlank()) {
            return List.of();
        }
        Map<String, PolicyChunkDocument> documents = new HashMap<>();
        repository.findBySourceVersionOrderByReference(sourceVersion)
                .forEach(document -> documents.put(document.reference(), document));
        List<PolicyChunkDocument> aligned = passages.stream().map(passage -> documents.get(passage.reference())).toList();
        if (aligned.stream().anyMatch(document -> document == null || document.embedding().isEmpty()
                || !embeddingModelName.equals(document.embeddingModel()))) {
            return List.of();
        }
        return aligned.stream().map(document -> {
            float[] vector = new float[document.embedding().size()];
            for (int index = 0; index < document.embedding().size(); index++) {
                vector[index] = document.embedding().get(index).floatValue();
            }
            return vector;
        }).toList();
    }

    synchronized void saveEmbeddings(List<float[]> embeddings, String embeddingModelName) {
        if (repository == null || embeddings == null || embeddings.size() != passages.size()
                || embeddingModelName == null || embeddingModelName.isBlank()) {
            return;
        }
        for (int index = 0; index < passages.size(); index++) {
            PolicyPassage passage = passages.get(index);
            PolicyChunkDocument document = repository.findById(PolicyChunkDocument.id(passage)).orElse(null);
            if (document == null) {
                throw new IllegalStateException("A versioned policy chunk disappeared during embedding indexing.");
            }
            List<Double> vector = new java.util.ArrayList<>(embeddings.get(index).length);
            for (float value : embeddings.get(index)) {
                vector.add((double) value);
            }
            repository.save(document.withEmbedding(vector, embeddingModelName, Instant.now()));
        }
    }

    static boolean isEffective(PolicyPassage passage, LocalDate today) {
        LocalDate effectiveDate = LocalDate.parse(passage.effectiveDate());
        if (effectiveDate.isAfter(today)) return false;
        return passage.validThrough() == null || !LocalDate.parse(passage.validThrough()).isBefore(today);
    }

    private static List<PolicyPassage> loadResource(ObjectMapper objectMapper) {
        try (InputStream input = new ClassPathResource("policy/synthetic-ap-sop-v1.json").getInputStream()) {
            PolicyPassage[] loaded = objectMapper.readValue(input, PolicyPassage[].class);
            if (loaded == null || loaded.length == 0) {
                throw new IllegalStateException("The synthetic policy corpus must contain at least one passage.");
            }
            List<PolicyPassage> passages = List.copyOf(Arrays.asList(loaded));
            if (passages.stream().anyMatch(passage -> passage == null
                    || passage.reference() == null || passage.reference().isBlank()
                    || passage.title() == null || passage.title().isBlank()
                    || passage.section() == null || passage.section().isBlank()
                    || passage.sourceVersion() == null || passage.sourceVersion().isBlank()
                    || passage.effectiveDate() == null || passage.effectiveDate().isBlank()
                    || passage.text() == null || passage.text().isBlank())
                    || new HashSet<>(passages.stream().map(PolicyPassage::reference).toList()).size() != passages.size()) {
                throw new IllegalStateException("The synthetic policy corpus contains a blank or duplicate passage.");
            }
            for (PolicyPassage passage : passages) {
                LocalDate effectiveDate = LocalDate.parse(passage.effectiveDate());
                if (passage.validThrough() != null
                        && LocalDate.parse(passage.validThrough()).isBefore(effectiveDate)) {
                    throw new IllegalStateException("A synthetic policy passage expires before its effective date: " + passage.reference());
                }
            }
            return passages;
        } catch (IOException exception) {
            throw new IllegalStateException("The synthetic AP policy corpus could not be loaded.", exception);
        }
    }
}
