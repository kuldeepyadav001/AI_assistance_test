package ai.arena.apagent.chat.retrieval;

import ai.arena.apagent.chat.persistence.PolicyChunkDocument;
import ai.arena.apagent.chat.persistence.PolicyChunkMongoRepository;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SyntheticPolicyCorpusTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void corpusIsPersistedAndEmbeddingsRemainVersionScoped() {
        Map<String, PolicyChunkDocument> data = new ConcurrentHashMap<>();
        PolicyChunkMongoRepository repository = repository(data);
        SyntheticPolicyCorpus initial = new SyntheticPolicyCorpus(objectMapper, repository);
        List<float[]> vectors = initial.passages().stream().map(ignored -> new float[]{0.25f, 0.75f}).toList();
        initial.saveEmbeddings(vectors, "bge-synthetic-test-v1");

        SyntheticPolicyCorpus reloaded = new SyntheticPolicyCorpus(objectMapper, repository);
        List<float[]> persisted = reloaded.loadEmbeddingsIfComplete("bge-synthetic-test-v1");

        assertEquals(initial.passages().size(), persisted.size());
        assertEquals(0.25f, persisted.getFirst()[0]);
        assertEquals("synthetic-ap-sop-v1", reloaded.passages().getFirst().sourceVersion());
        assertTrue(reloaded.loadEmbeddingsIfComplete("different-embedding-model").isEmpty(),
                "A changed embedding model must rebuild rather than silently reuse incompatible vectors.");
    }

    @Test
    void changedContentCannotSilentlyReuseAnExistingVersionedChunk() {
        Map<String, PolicyChunkDocument> data = new ConcurrentHashMap<>();
        PolicyChunkMongoRepository repository = repository(data);
        SyntheticPolicyCorpus initial = new SyntheticPolicyCorpus(objectMapper, repository);
        PolicyPassage original = initial.passages().getFirst();
        data.put(PolicyChunkDocument.id(original), new PolicyChunkDocument(
                PolicyChunkDocument.id(original), original.reference(), original.title(), original.section(),
                original.sourceVersion(), original.effectiveDate(), original.validThrough(), original.text() + " edited",
                List.of(), null, null));

        assertThrows(IllegalStateException.class, () -> new SyntheticPolicyCorpus(objectMapper, repository));
    }

    @Test
    void futureOrExpiredPolicyPassagesAreNotRetrievable() {
        LocalDate today = LocalDate.of(2026, 12, 8);
        PolicyPassage future = new PolicyPassage("P#future", "Guide", "Future section", "v2",
                "2027-01-01", null, "Future synthetic rule.");
        PolicyPassage expired = new PolicyPassage("P#expired", "Guide", "Expired section", "v1",
                "2025-01-01", "2026-12-07", "Expired synthetic rule.");
        PolicyPassage current = new PolicyPassage("P#current", "Guide", "Current section", "v1",
                "2025-01-01", "2026-12-08", "Current synthetic rule.");

        assertFalse(SyntheticPolicyCorpus.isEffective(future, today));
        assertFalse(SyntheticPolicyCorpus.isEffective(expired, today));
        assertTrue(SyntheticPolicyCorpus.isEffective(current, today));
    }

    private static PolicyChunkMongoRepository repository(Map<String, PolicyChunkDocument> data) {
        PolicyChunkMongoRepository repository = mock(PolicyChunkMongoRepository.class);
        when(repository.findById(anyString())).thenAnswer(invocation -> Optional.ofNullable(data.get(invocation.getArgument(0))));
        when(repository.findBySourceVersionOrderByReference(anyString())).thenAnswer(invocation -> data.values().stream()
                .filter(document -> invocation.getArgument(0).equals(document.sourceVersion()))
                .sorted(java.util.Comparator.comparing(PolicyChunkDocument::reference)).toList());
        doAnswer(invocation -> {
            PolicyChunkDocument document = invocation.getArgument(0);
            data.put(document.id(), document);
            return document;
        }).when(repository).save(any(PolicyChunkDocument.class));
        return repository;
    }
}
