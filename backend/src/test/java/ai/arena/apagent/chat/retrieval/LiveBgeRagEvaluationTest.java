package ai.arena.apagent.chat.retrieval;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Opt-in real BGE retrieval evaluation. Requires a local llama-server --embedding endpoint. */
@SpringBootTest(properties = {
        "spring.ai.model.embedding=openai",
        "spring.ai.openai.embedding.base-url=${LLAMA_CPP_EMBEDDING_BASE_URL:http://127.0.0.1:8082/v1}",
        "spring.ai.openai.embedding.api-key=${LLAMA_CPP_EMBEDDING_API_KEY:local-bge-evaluation-only}",
        "spring.ai.openai.embedding.model=${LLAMA_CPP_EMBEDDING_MODEL:bge-small-en-v1.5-q8_0}",
        "ap-agent.rag.embedding-enabled=true",
        "ap-agent.ai.enabled=false"
})
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "ap-agent.live.bge.integration", matches = "true")
class LiveBgeRagEvaluationTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private PolicyRetriever retriever;

    @Test
    void liveLocalBgeMeetsTheFixedVersionedRetrievalGate() throws IOException {
        SyntheticChatEvaluationTest.EvaluationDataset dataset;
        try (InputStream input = getClass().getClassLoader()
                .getResourceAsStream("evaluation/synthetic-chat-eval-v1.json")) {
            assertNotNull(input, "The fixed synthetic retrieval set must be packaged in test resources.");
            dataset = objectMapper.readValue(input, SyntheticChatEvaluationTest.EvaluationDataset.class);
        }
        assertEquals("synthetic-chat-eval-v1", dataset.datasetVersion());
        assertEquals("synthetic-ap-sop-v1", dataset.policyVersion());
        assertTrue(dataset.topK() > 0 && dataset.topK() <= 5);

        int supportedQueries = 0;
        int supportedHits = 0;
        int unsupportedQueries = 0;
        int unsupportedLeaks = 0;
        for (SyntheticChatEvaluationTest.EvaluationQuery query : dataset.queries()) {
            List<String> references = retriever.retrieve(query.question(), dataset.topK()).stream()
                    .map(PolicyPassage::reference)
                    .toList();
            if (query.mustAbstain()) {
                unsupportedQueries++;
                if (!references.isEmpty()) unsupportedLeaks++;
                assertTrue(references.isEmpty(), query.id() + " retrieved unrelated policy passages: " + references);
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
        System.out.printf("Live BGE evaluation %s using model '%s': recall@%d=%.3f (%d/%d), "
                        + "unsupported leak rate=%.3f (%d/%d)%n",
                dataset.datasetVersion(), System.getenv().getOrDefault("LLAMA_CPP_EMBEDDING_MODEL", "bge-small-en-v1.5-q8_0"),
                dataset.topK(), recallAtK, supportedHits, supportedQueries,
                unsupportedLeakRate, unsupportedLeaks, unsupportedQueries);
        assertEquals(1.0, recallAtK, 0.0001, "The local BGE model must retrieve every gold passage in the fixed set.");
        assertEquals(0.0, unsupportedLeakRate, 0.0001, "The local BGE model must not retrieve passages for the unrelated query.");
    }
}
