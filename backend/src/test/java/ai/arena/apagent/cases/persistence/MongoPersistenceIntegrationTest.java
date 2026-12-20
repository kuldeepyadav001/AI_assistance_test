package ai.arena.apagent.cases.persistence;

import ai.arena.apagent.cases.api.InvoiceLineRequest;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.cases.api.ReviewRequest;
import ai.arena.apagent.cases.application.CaseStore;
import ai.arena.apagent.cases.application.InvoiceTriageService;
import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.domain.ReviewAction;
import ai.arena.apagent.cases.domain.WorkflowConflictException;
import ai.arena.apagent.triage.InvoiceTriageEngine;
import ai.arena.apagent.chat.persistence.PolicyChunkMongoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Opt-in live Mongo test; uses and clears only the dedicated ap_agent_demo_mongo_test database. */
@SpringBootTest
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "spring.data.mongodb.uri=mongodb://127.0.0.1:27017/ap_agent_demo_mongo_test",
        "ap-agent.demo-users.requester-password=mongo-integration-requester",
        "ap-agent.demo-users.reviewer-password=mongo-integration-reviewer",
        "ap-agent.security.jwt-secret=dGVzdC1tb25nby1pbnRlZ3JhdGlvbi1zZWNyZXQtMzItYnl0ZXMtc2FmZQ==",
        "ap-agent.ai.enabled=false",
        "ap-agent.rag.embedding-enabled=false"
})
@EnabledIfSystemProperty(named = "ap-agent.mongodb.integration", matches = "true")
class MongoPersistenceIntegrationTest {
    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private InvoiceCaseMongoRepository repository;
    @Autowired private InvoiceTriageService service;
    @Autowired private PolicyChunkMongoRepository policyRepository;
    @Autowired private CaseStore caseStore;
    @Autowired private InvoiceTriageEngine triageEngine;
    @Autowired private Clock clock;

    @BeforeEach
    void clearOnlyDedicatedTestCollections() {
        mongoTemplate.remove(new Query(), InvoiceCase.class);
    }

    @Test
    void checkedInSyntheticPolicyCorpusIsVersionedInTheDedicatedMongoDatabase() {
        var passages = policyRepository.findBySourceVersionOrderByReference("synthetic-ap-sop-v1");

        assertEquals(6, passages.size());
        assertTrue(passages.stream().allMatch(document -> document.embedding().isEmpty()));
        assertTrue(passages.stream().allMatch(document -> document.embeddingModel() == null));
        assertTrue(passages.stream().allMatch(document -> document.id().startsWith("synthetic-ap-sop-v1::")));
    }

    @Test
    void idempotencyAndReviewHistoryPersistAsVersionedMongoDocuments() {
        InvoiceSubmissionRequest invoice = invoice("MONGO-IT-001");
        InvoiceCase created = service.submit("mongo-it-requester", invoice, "mongo-it-key-1");
        InvoiceCase replay = service.submit("mongo-it-requester", invoice, "mongo-it-key-1");
        assertEquals(created.id(), replay.id());
        assertNotNull(created.version());

        InvoiceCase approved = service.review(created.id(), "mongo-it-reviewer",
                new ReviewRequest(ReviewAction.APPROVE_FOR_NEXT_STEP, null));
        InvoiceCase reloaded = new MongoCaseStore(repository).findById(created.id()).orElseThrow();

        assertEquals(CaseStatus.APPROVED_FOR_NEXT_STEP, reloaded.status());
        assertEquals(1L, reloaded.version());
        assertEquals(2, reloaded.events().size());
        assertEquals(approved.events().get(1).actor(), reloaded.events().get(1).actor());
        assertEquals(approved.events().get(1).action(), reloaded.events().get(1).action());
        assertTrue(!reloaded.events().get(1).at().isAfter(approved.events().get(1).at()));
        assertNotNull(reloaded.triageMetadata());
        assertEquals("synthetic-ap-rules-v1", reloaded.triageMetadata().ruleVersion());
    }

    @Test
    void concurrentCrossServiceSameKeySubmissionsCollapseToOneMongoCase() throws Exception {
        InvoiceSubmissionRequest invoice = invoice("MONGO-IT-IDEMPOTENT");
        InvoiceTriageService secondService = new InvoiceTriageService(caseStore, triageEngine, clock);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> submitConcurrently(service, invoice, ready, start));
            var second = executor.submit(() -> submitConcurrently(secondService, invoice, ready, start));
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            InvoiceCase one = first.get(10, TimeUnit.SECONDS);
            InvoiceCase two = second.get(10, TimeUnit.SECONDS);
            assertEquals(one.id(), two.id());
            assertEquals(1, repository.count());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void distinctDuplicateCasesRemainVisibleAndConcurrentReviewsCannotOverwrite() throws Exception {
        InvoiceSubmissionRequest invoice = invoice("MONGO-IT-002");
        InvoiceCase original = service.submit("mongo-it-requester", invoice, "mongo-it-key-2");
        InvoiceCase duplicate = service.submit("mongo-it-requester", invoice, "mongo-it-key-3");
        assertNotEquals(original.id(), duplicate.id());
        assertEquals(CaseStatus.ON_HOLD, duplicate.status());

        InvoiceCase reviewTarget = service.submit("mongo-it-requester", invoice("MONGO-IT-003"), "mongo-it-key-4");
        InvoiceTriageService secondService = new InvoiceTriageService(caseStore, triageEngine, clock);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> reviewConcurrently(service, reviewTarget.id(),
                    new ReviewRequest(ReviewAction.APPROVE_FOR_NEXT_STEP, null), ready, start, successes, conflicts));
            var second = executor.submit(() -> reviewConcurrently(secondService, reviewTarget.id(),
                    new ReviewRequest(ReviewAction.RETURN, "Synthetic concurrent review"), ready, start, successes, conflicts));
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        InvoiceCase persisted = repository.findById(reviewTarget.id()).orElseThrow();
        assertEquals(1, successes.get());
        assertEquals(1, conflicts.get());
        assertEquals(2, persisted.events().size());
        assertEquals(1L, persisted.version());
    }

    private static InvoiceCase submitConcurrently(
            InvoiceTriageService target,
            InvoiceSubmissionRequest invoice,
            CountDownLatch ready,
            CountDownLatch start
    ) throws Exception {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Concurrent test did not start.");
        return target.submit("mongo-it-requester", invoice, "mongo-it-concurrent-shared-key");
    }

    private static void reviewConcurrently(
            InvoiceTriageService target,
            String caseId,
            ReviewRequest request,
            CountDownLatch ready,
            CountDownLatch start,
            AtomicInteger successes,
            AtomicInteger conflicts
    ) {
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Concurrent test did not start.");
            target.review(caseId, "mongo-it-reviewer", request);
            successes.incrementAndGet();
        } catch (WorkflowConflictException expected) {
            conflicts.incrementAndGet();
        } catch (Exception exception) {
            throw new RuntimeException(exception);
        }
    }

    private static InvoiceSubmissionRequest invoice(String invoiceNumber) {
        return new InvoiceSubmissionRequest(invoiceNumber, "V-100", "PO-1001",
                java.time.LocalDate.of(2026, 12, 1), "INR",
                java.util.List.of(new InvoiceLineRequest("LINE-1", "Synthetic paper",
                        new java.math.BigDecimal("10"), new java.math.BigDecimal("100.00"), new java.math.BigDecimal("1000.00"))),
                new java.math.BigDecimal("1000.00"), new java.math.BigDecimal("180.00"), new java.math.BigDecimal("1180.00"));
    }
}
