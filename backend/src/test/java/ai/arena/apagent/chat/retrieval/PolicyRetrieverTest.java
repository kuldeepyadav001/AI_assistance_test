package ai.arena.apagent.chat.retrieval;

import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PolicyRetrieverTest {
    private final PolicyRetriever retriever = new PolicyRetriever(new SyntheticPolicyCorpus(new ObjectMapper()));

    @Test
    void duplicateQuestionRetrievesTheVersionedDuplicatePassage() {
        var passages = retriever.retrieve("How should I review a duplicate invoice?", 3);

        assertTrue(passages.stream().anyMatch(passage -> passage.reference().equals("POLICY:DEMO-AP-001#3")));
        assertEquals("synthetic-ap-sop-v1", passages.stream()
                .filter(passage -> passage.reference().equals("POLICY:DEMO-AP-001#3"))
                .findFirst().orElseThrow().sourceVersion());
    }

    @Test
    void unrelatedQuestionDoesNotReceiveArbitraryPolicyChunks() {
        assertTrue(retriever.retrieve("What is the weather tomorrow?", 3).isEmpty());
    }

    @Test
    void optionalEmbeddingRetrieverUsesCosineSimilarityAndConfiguredTopK() {
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        List<float[]> vectors = new ArrayList<>();
        for (int index = 0; index < 6; index++) {
            vectors.add(index == 2 ? new float[]{1.0f, 0.0f} : new float[]{0.0f, 1.0f});
        }
        when(embeddingModel.embed("duplicate invoice")).thenReturn(new float[]{1.0f, 0.0f});
        when(embeddingModel.embed(anyList())).thenReturn(vectors);
        PolicyRetriever embeddingRetriever = new PolicyRetriever(
                new SyntheticPolicyCorpus(new ObjectMapper()), embeddingModel, true, 0.9);

        var passages = embeddingRetriever.retrieve("duplicate invoice", 1);

        assertEquals(1, passages.size());
        assertEquals("POLICY:DEMO-AP-001#3", passages.getFirst().reference());
    }

    @Test
    void missingReceiptQuestionRetrievesReceivingAndAbstentionGuidance() {
        var passages = retriever.retrieve("What should happen if receipt evidence is missing?", 3);

        assertTrue(passages.stream().anyMatch(passage -> passage.reference().equals("POLICY:DEMO-AP-001#4")));
        assertTrue(passages.stream().anyMatch(passage -> passage.reference().equals("POLICY:DEMO-AP-001#6")));
    }
}
