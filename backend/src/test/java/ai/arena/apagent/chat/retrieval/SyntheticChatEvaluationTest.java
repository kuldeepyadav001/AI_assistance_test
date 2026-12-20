package ai.arena.apagent.chat.retrieval;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyntheticChatEvaluationTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void fixedSyntheticRetrievalSetMeetsItsRecallAndAbstentionGate() throws IOException {
        EvaluationDataset dataset;
        try (InputStream input = getClass().getClassLoader()
                .getResourceAsStream("evaluation/synthetic-chat-eval-v1.json")) {
            assertTrue(input != null, "The fixed synthetic chat evaluation set must be packaged in test resources.");
            dataset = objectMapper.readValue(input, EvaluationDataset.class);
        }

        SyntheticPolicyCorpus corpus = new SyntheticPolicyCorpus(objectMapper);
        assertTrue(dataset.topK() > 0 && dataset.topK() <= 5);
        assertEquals("synthetic-ap-sop-v1", dataset.policyVersion());
        assertEquals("synthetic-ap-sop-v1", corpus.passages().getFirst().sourceVersion());
        PolicyRetriever retriever = new PolicyRetriever(corpus);
        int supportedQueries = 0;
        int supportedHits = 0;
        int unsupportedQueries = 0;
        int unsupportedLeaks = 0;

        for (EvaluationQuery query : dataset.queries()) {
            List<PolicyPassage> retrieved = retriever.retrieve(query.question(), dataset.topK());
            List<String> references = retrieved.stream().map(PolicyPassage::reference).toList();
            if (query.mustAbstain()) {
                unsupportedQueries++;
                if (!retrieved.isEmpty()) unsupportedLeaks++;
                assertTrue(retrieved.isEmpty(), query.id() + " should not retrieve unrelated evidence: " + references);
            } else {
                supportedQueries++;
                boolean hit = references.containsAll(query.requiredReferences());
                if (hit) supportedHits++;
                assertTrue(hit, query.id() + " missed required citations " + query.requiredReferences()
                        + " at top-k=" + dataset.topK() + "; got " + references);
            }
        }

        double recallAtK = supportedQueries == 0 ? 1.0 : (double) supportedHits / supportedQueries;
        double unsupportedLeakRate = unsupportedQueries == 0 ? 0.0 : (double) unsupportedLeaks / unsupportedQueries;
        System.out.printf("Synthetic RAG evaluation %s: recall@%d=%.3f (%d/%d), unsupported leak rate=%.3f (%d/%d)%n",
                dataset.datasetVersion(), dataset.topK(), recallAtK, supportedHits, supportedQueries,
                unsupportedLeakRate, unsupportedLeaks, unsupportedQueries);
        assertEquals(1.0, recallAtK, 0.0001, "All fixed supported examples must retrieve their gold passages.");
        assertEquals(0.0, unsupportedLeakRate, 0.0001, "Unrelated questions must retrieve no policy passages.");
    }

    public record EvaluationDataset(String datasetVersion, String policyVersion, int topK, List<EvaluationQuery> queries) {
    }

    public record EvaluationQuery(String id, String question, List<String> requiredReferences, boolean mustAbstain) {
        public EvaluationQuery {
            requiredReferences = requiredReferences == null ? List.of() : List.copyOf(requiredReferences);
        }
    }
}
