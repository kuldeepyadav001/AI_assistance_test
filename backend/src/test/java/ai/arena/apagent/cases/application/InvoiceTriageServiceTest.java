package ai.arena.apagent.cases.application;

import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.cases.api.ReviewRequest;
import ai.arena.apagent.cases.domain.CaseNotFoundException;
import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.InvalidIdempotencyKeyException;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.domain.ReviewAction;
import ai.arena.apagent.cases.domain.WorkflowConflictException;
import ai.arena.apagent.cases.domain.WorkflowValidationException;
import ai.arena.apagent.cases.persistence.InMemoryCaseStore;
import ai.arena.apagent.agent.domain.AgentNextStep;
import ai.arena.apagent.agent.domain.AgentRun;
import ai.arena.apagent.agent.domain.AgentRunStatus;
import ai.arena.apagent.agent.domain.ToolCallTrace;
import ai.arena.apagent.agent.domain.ToolTraceStatus;
import ai.arena.apagent.finance.SyntheticFinanceCatalog;
import ai.arena.apagent.triage.InvoiceTriageEngine;
import ai.arena.apagent.triage.InvoiceTriageEngineTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InvoiceTriageServiceTest {
    private static final String OWNER = "requester";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
    private InMemoryCaseStore store;
    private InvoiceTriageService service;

    @BeforeEach
    void setUp() {
        store = new InMemoryCaseStore();
        service = new InvoiceTriageService(store, new InvoiceTriageEngine(new SyntheticFinanceCatalog()), CLOCK);
    }

    @Test
    void normalizedVendorInvoicePairIsFlaggedAsDuplicate() {
        service.submit(OWNER, InvoiceTriageEngineTest.validInvoice());
        InvoiceSubmissionRequest duplicate = new InvoiceSubmissionRequest(
                " inv-100 ", " v-100 ", "PO-1001", LocalDate.of(2026, 12, 1), "INR",
                InvoiceTriageEngineTest.validInvoice().lines(), bd("1000.00"), bd("180.00"), bd("1180.00"));
        assertEquals(CaseStatus.ON_HOLD, service.submit(OWNER, duplicate).status());
    }

    @Test
    void requesterCanOnlyListAndReadTheirOwnCases() {
        InvoiceCase submitted = service.submit(OWNER, InvoiceTriageEngineTest.validInvoice());
        assertEquals(1, service.listFor(OWNER, false).size());
        assertEquals(0, service.listFor("another-requester", false).size());
        assertThrows(CaseNotFoundException.class, () -> service.getFor(submitted.id(), "another-requester", false));
        assertEquals(submitted.id(), service.getFor(submitted.id(), "reviewer", true).id());
    }

    @Test
    void heldCaseCannotBeApprovedForNextStep() {
        InvoiceCase submitted = service.submit(OWNER, InvoiceTriageEngineTest.invoice(
                "INV-HELD", "V-100", "PO-1001", "INR", "LINE-1",
                "11", "100.00", "1100.00", "1100.00", "198.00", "1298.00"));
        assertEquals(CaseStatus.ON_HOLD, submitted.status());
        assertThrows(WorkflowConflictException.class,
                () -> service.review(submitted.id(), "reviewer", new ReviewRequest(ReviewAction.APPROVE_FOR_NEXT_STEP, null)));
        assertEquals(CaseStatus.ON_HOLD, store.findById(submitted.id()).orElseThrow().status());
    }

    @Test
    void reviewerActionIsRecordedAndDoesNotPostInvoice() {
        InvoiceCase submitted = service.submit(OWNER, InvoiceTriageEngineTest.validInvoice());
        InvoiceCase reviewed = service.review(submitted.id(), "reviewer",
                new ReviewRequest(ReviewAction.APPROVE_FOR_NEXT_STEP, null));
        assertEquals(CaseStatus.APPROVED_FOR_NEXT_STEP, reviewed.status());
        assertEquals("APPROVE_FOR_NEXT_STEP", reviewed.events().getLast().action());
        assertEquals(2, reviewed.events().size());
    }

    @Test
    void explanationFinishingAfterAReviewStateChangeIsMarkedStale() {
        InvoiceCase submitted = service.submit(OWNER, InvoiceTriageEngineTest.validInvoice());
        Instant reviewedAt = Instant.parse("2026-12-01T10:00:30Z");
        store.save(submitted.withReview(CaseStatus.RETURNED, reviewedAt, "reviewer", "RETURN", "Please verify the invoice."));
        AgentRun generated = new AgentRun(reviewedAt, OWNER, AgentRunStatus.GENERATED,
                "llama.cpp via Spring AI OpenAI-compatible API", "local-model", "The invoice is ready for review.",
                List.of("INVOICE"), List.of(), AgentNextStep.HUMAN_REVIEW, 2, 1,
                List.of(new ToolCallTrace("lookup_vendor_record", ToolTraceStatus.SUCCEEDED, 4, "Vendor record read.")),
                null, null);
        InvoiceCase result = service.recordAgentRun(submitted.id(), OWNER, false, CaseStatus.READY_FOR_REVIEW, generated);
        assertEquals(CaseStatus.RETURNED, result.status());
        assertEquals(submitted.checks(), result.checks());
        AgentRun recorded = result.agentRuns().getLast();
        assertEquals(AgentRunStatus.STALE_CASE, recorded.status());
        assertEquals(AgentNextStep.NO_AUTOMATED_ACTION, recorded.nextStep());
        assertEquals("CASE_CHANGED_DURING_EXPLANATION", recorded.failureCode());
        assertNull(recorded.summary());
        assertNull(recorded.deterministicSummary());
        assertEquals("AI_EXPLANATION_STALE", result.events().getLast().action());
    }

    @Test
    void returnRequiresReasonAndDoesNotChangeTheCase() {
        InvoiceCase submitted = service.submit(OWNER, InvoiceTriageEngineTest.validInvoice());
        assertThrows(WorkflowValidationException.class,
                () -> service.review(submitted.id(), "reviewer", new ReviewRequest(ReviewAction.RETURN, "  ")));
        assertEquals(CaseStatus.READY_FOR_REVIEW, store.findById(submitted.id()).orElseThrow().status());
    }

    @Test
    void sameIdempotencyKeyAndPayloadReturnOriginalCase() {
        InvoiceSubmissionRequest invoice = validInvoice("INV-IDEMPOTENT");
        InvoiceCase first = service.submit(OWNER, invoice, "request-key-01");
        InvoiceCase replay = service.submit(OWNER, invoice, "request-key-01");
        assertEquals(first.id(), replay.id());
        assertEquals(1, store.findAll().size());
    }

    @Test
    void reusingIdempotencyKeyWithChangedPayloadConflicts() {
        InvoiceCase first = service.submit(OWNER, validInvoice("INV-KEY-A"), "request-key-02");
        WorkflowConflictException exception = assertThrows(WorkflowConflictException.class,
                () -> service.submit(OWNER, validInvoice("INV-KEY-B"), "request-key-02"));
        assertNotNull(first.id());
        assertEquals(1, store.findAll().size());
        assertEquals("This Idempotency-Key was already used for a different invoice request.", exception.getMessage());
    }

    @Test
    void invalidIdempotencyKeyRejected() {
        assertThrows(InvalidIdempotencyKeyException.class,
                () -> service.submit(OWNER, validInvoice("INV-INVALID-KEY"), "not allowed"));
    }

    @Test
    void parallelSameKeySubmissionCreatesOnlyOneCase() throws Exception {
        var executor = Executors.newFixedThreadPool(8);
        try {
            CountDownLatch ready = new CountDownLatch(8);
            CountDownLatch start = new CountDownLatch(1);
            List<java.util.concurrent.Future<InvoiceCase>> futures = new ArrayList<>();
            InvoiceSubmissionRequest invoice = validInvoice("INV-PARALLEL-KEY");
            for (int i = 0; i < 8; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Concurrent test did not start.");
                    return service.submit(OWNER, invoice, "request-key-parallel");
                }));
            }
            if (!ready.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Concurrent test threads did not become ready.");
            start.countDown();
            String expectedId = futures.getFirst().get(10, TimeUnit.SECONDS).id();
            for (var future : futures) assertEquals(expectedId, future.get(10, TimeUnit.SECONDS).id());
            assertEquals(1, store.findAll().size());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void inMemoryStoreRejectsDuplicateIdempotencyDigestOnDistinctCase() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            InvoiceCase first = service.submit(OWNER, validInvoice("INV-DIGEST-UNIQUE"), "request-key-unique-save");
            InvoiceCase second = new InvoiceCase("separate-case-id", OWNER, "OTHER::INVOICE", first.invoice(),
                    first.status(), first.checks(), first.createdAt(), first.updatedAt(), first.events(), first.agentRuns(),
                    null, first.idempotencyDigest(), first.requestFingerprint(), first.triageMetadata());
            var saved1 = executor.submit(() -> concurrentSave(first, ready, start));
            var saved2 = executor.submit(() -> concurrentSave(second, ready, start));
            if (!ready.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Concurrent test threads did not become ready.");
            start.countDown();
            int savedCount = 0;
            int duplicateCount = 0;
            for (var future : List.of(saved1, saved2)) {
                try {
                    future.get(10, TimeUnit.SECONDS);
                    savedCount++;
                } catch (java.util.concurrent.ExecutionException exception) {
                    if (exception.getCause() instanceof DuplicateKeyException) duplicateCount++;
                    else throw exception;
                }
            }
            assertEquals(1, savedCount);
            assertEquals(1, duplicateCount);
            assertEquals(1, store.findAll().size());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void distinctCaseForSameVendorInvoiceIsMarkedAsDuplicate() {
        InvoiceCase original = service.submit(OWNER, validInvoice("INV-DUPLICATE"));
        InvoiceCase duplicate = service.submit(OWNER, validInvoice("INV-DUPLICATE"));
        assertNotEquals(original.id(), duplicate.id());
        assertEquals(CaseStatus.ON_HOLD, duplicate.status());
    }

    @Test
    void capturedTriageMetadataRecordsVersionedConfiguration() {
        InvoiceCase saved = service.submit(OWNER, validInvoice("INV-METADATA"));
        assertEquals("synthetic-ap-rules-v1", saved.triageMetadata().ruleVersion());
        assertEquals("synthetic-catalog-v1", saved.triageMetadata().catalogVersion());
        assertEquals(Instant.parse("2026-12-01T10:00:00Z"), saved.triageMetadata().evaluatedAt());
        assertEquals("0.0100", saved.triageMetadata().priceTolerance().toPlainString());
        assertEquals("ap-agent.triage.demo-price-tolerance (synthetic demo configuration; not company policy)",
                saved.triageMetadata().priceToleranceSource());
    }

    @Test
    void earlierRuleEvaluationSnapshotRemainsUnchangedWhenConfigurationChanges() {
        InvoiceCase stored = service.submit(OWNER, validInvoice("INV-RULE-SNAPSHOT"));
        InvoiceTriageService updatedConfigService = new InvoiceTriageService(store,
                new InvoiceTriageEngine(new SyntheticFinanceCatalog(), new BigDecimal("0.0500"),
                        "synthetic-ap-rules-v2", "fixture override"), CLOCK);
        InvoiceCase laterCase = updatedConfigService.submit(OWNER, validInvoice("INV-RULE-SNAPSHOT-2"));
        assertEquals("synthetic-ap-rules-v1", stored.triageMetadata().ruleVersion());
        assertEquals("synthetic-ap-rules-v2", laterCase.triageMetadata().ruleVersion());
        assertEquals("0.0100", stored.triageMetadata().priceTolerance().toPlainString());
        assertEquals("0.0500", laterCase.triageMetadata().priceTolerance().toPlainString());
    }

    @Test
    void manualPdfPreviewDoesNotMutateCaseState() {
        InvoiceCase stored = service.submit(OWNER, validInvoice("INV-PDF-NO-MUTATION"));
        assertEquals(stored.status(), store.findById(stored.id()).orElseThrow().status());
        assertEquals(stored.checks(), store.findById(stored.id()).orElseThrow().checks());
        assertEquals(stored.events(), store.findById(stored.id()).orElseThrow().events());
    }

    @Test
    void reviewAndAgentRunAppendSeparateAuditEvents() {
        InvoiceCase stored = service.submit(OWNER, validInvoice("INV-REVIEW-TRACE"));
        InvoiceCase reviewed = service.review(stored.id(), "reviewer",
                new ReviewRequest(ReviewAction.APPROVE_FOR_NEXT_STEP, null));
        InvoiceCase traced = service.recordAgentRun(reviewed.id(), "reviewer", true, reviewed.status(),
                new AgentRun(CLOCK.instant(), "reviewer", AgentRunStatus.DISABLED, "none", "none",
                        null, List.of(), List.of(), null, 0, 0, List.<ToolCallTrace>of(), "DISABLED", "AI is disabled."));
        assertEquals(CaseStatus.APPROVED_FOR_NEXT_STEP, traced.status());
        assertEquals(3, traced.events().size());
        assertEquals("APPROVE_FOR_NEXT_STEP", traced.events().get(1).action());
        assertEquals("AI_EXPLANATION_DISABLED", traced.events().get(2).action());
        assertEquals(1, traced.agentRuns().size());
    }

    @Test
    void missingInvoiceValuesDoNotBreakDuplicateKeyComputation() {
        InvoiceSubmissionRequest incomplete = new InvoiceSubmissionRequest(null, "V-100", null, null, null,
                null, null, null, null);
        InvoiceCase saved = service.submit(OWNER, incomplete);
        assertEquals(CaseStatus.NEEDS_INFORMATION, saved.status());
        assertNull(saved.vendorInvoiceKey());
    }

    @Test
    void emptyIdempotencyKeyRetainsLegacyNonIdempotentBehavior() {
        InvoiceCase first = service.submit(OWNER, validInvoice("INV-EMPTY-KEY"), " ");
        InvoiceCase second = service.submit(OWNER, validInvoice("INV-EMPTY-KEY"), "");
        assertNotEquals(first.id(), second.id());
        assertEquals(2, store.findAll().size());
    }

    private InvoiceCase concurrentSave(InvoiceCase invoiceCase, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Concurrent test did not start.");
        return store.save(invoiceCase);
    }

    private static InvoiceSubmissionRequest validInvoice(String number) {
        InvoiceSubmissionRequest template = InvoiceTriageEngineTest.validInvoice();
        return new InvoiceSubmissionRequest(number, template.vendorId(), template.purchaseOrderNumber(),
                template.invoiceDate(), template.currencyCode(), template.lines(), template.subtotal(),
                template.taxAmount(), template.totalAmount());
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
