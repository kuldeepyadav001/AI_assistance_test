package ai.arena.apagent.triage;

import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.api.InvoiceLineRequest;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.finance.SyntheticFinanceCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class InvoiceTriageEngineTest {
    private InvoiceTriageEngine engine;

    @BeforeEach
    void setUp() {
        engine = new InvoiceTriageEngine(new SyntheticFinanceCatalog());
    }

    @Test
    void exactMatchIsReadyForHumanReviewNotApproved() {
        var result = engine.evaluate(validInvoice(), false);
        assertEquals(CaseStatus.READY_FOR_REVIEW, result.status());
        assertTrue(result.checks().stream().allMatch(check -> check.outcome().name().equals("PASS")));
    }

    @Test
    void duplicateIsHeld() {
        assertEquals(CaseStatus.ON_HOLD, engine.evaluate(validInvoice(), true).status());
    }

    @Test
    void missingInvoiceNumberNeedsInformation() {
        var result = engine.evaluate(new InvoiceSubmissionRequest(null, "V-100", "PO-1001",
                LocalDate.of(2026, 12, 1), "INR", validInvoice().lines(), bd("1000.00"), bd("180.00"), bd("1180.00")), false);
        assertEquals(CaseStatus.NEEDS_INFORMATION, result.status());
    }

    @Test
    void unknownVendorNeedsInformationWhenReferenceIsAlsoMissing() {
        var result = engine.evaluate(invoice("INV-UNKNOWN", "V-999", "PO-404", "INR", "LINE-1",
                "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false);
        assertEquals(CaseStatus.NEEDS_INFORMATION, result.status());
    }

    @Test
    void inactiveVendorIsHeld() {
        var result = engine.evaluate(invoice("INV-INACTIVE", "V-200", "PO-1002", "INR", "LINE-1",
                "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false);
        assertEquals(CaseStatus.ON_HOLD, result.status());
    }

    @Test
    void missingPurchaseOrderNeedsInformation() {
        var result = engine.evaluate(invoice("INV-NO-PO", "V-100", "PO-404", "INR", "LINE-1",
                "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false);
        assertEquals(CaseStatus.NEEDS_INFORMATION, result.status());
    }

    @Test
    void vendorPurchaseOrderMismatchIsHeld() {
        var result = engine.evaluate(invoice("INV-MISMATCH", "V-101", "PO-1001", "INR", "LINE-1",
                "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false);
        assertEquals(CaseStatus.ON_HOLD, result.status());
    }

    @Test
    void currencyMismatchIsHeld() {
        var result = engine.evaluate(invoice("INV-CURRENCY", "V-100", "PO-1001", "USD", "LINE-1",
                "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false);
        assertEquals(CaseStatus.ON_HOLD, result.status());
    }

    @Test
    void missingReceiptNeedsInformation() {
        var result = engine.evaluate(invoice("INV-NO-RECEIPT", "V-100", "PO-1003", "INR", "LINE-3",
                "1", "100.00", "100.00", "100.00", "18.00", "118.00"), false);
        assertEquals(CaseStatus.NEEDS_INFORMATION, result.status());
    }

    @Test
    void invoicedQuantityAboveReceiptIsHeld() {
        var result = engine.evaluate(invoice("INV-OVER-RECEIPT", "V-100", "PO-1001", "INR", "LINE-1",
                "11", "100.00", "1100.00", "1100.00", "198.00", "1298.00"), false);
        assertEquals(CaseStatus.ON_HOLD, result.status());
    }

    @Test
    void exactSyntheticOnePercentPriceBoundaryPasses() {
        var result = engine.evaluate(invoice("INV-BOUNDARY", "V-100", "PO-1001", "INR", "LINE-1",
                "10", "101.00", "1010.00", "1010.00", "181.80", "1191.80"), false);
        assertEquals(CaseStatus.READY_FOR_REVIEW, result.status());
    }

    @Test
    void priceVarianceAboveSyntheticToleranceIsHeld() {
        var result = engine.evaluate(invoice("INV-OVER-TOL", "V-100", "PO-1001", "INR", "LINE-1",
                "10", "101.01", "1010.10", "1010.10", "181.82", "1191.92"), false);
        assertEquals(CaseStatus.ON_HOLD, result.status());
    }

    @Test
    void splitInvoiceLinesAreAggregatedBeforeReceiptComparison() {
        var invoice = new InvoiceSubmissionRequest("INV-SPLIT", "V-100", "PO-1001",
                LocalDate.of(2026, 12, 1), "INR",
                List.of(
                        new InvoiceLineRequest("LINE-1", "Paper part A", bd("6"), bd("100.00"), bd("600.00")),
                        new InvoiceLineRequest("LINE-1", "Paper part B", bd("6"), bd("100.00"), bd("600.00"))
                ), bd("1200.00"), bd("216.00"), bd("1416.00"));

        var result = engine.evaluate(invoice, false);
        assertEquals(CaseStatus.ON_HOLD, result.status());
        assertTrue(result.checks().stream().anyMatch(check -> check.code().equals("RECEIPT_QUANTITY")
                && check.outcome().name().equals("ON_HOLD")));
    }

    @Test
    void knownReceiptExceptionIsNotMaskedByAnotherUnknownLine() {
        var invoice = new InvoiceSubmissionRequest("INV-KNOWN-AND-UNKNOWN", "V-100", "PO-1001",
                LocalDate.of(2026, 12, 1), "INR",
                List.of(
                        new InvoiceLineRequest("LINE-1", "Paper", bd("11"), bd("100.00"), bd("1100.00")),
                        new InvoiceLineRequest("LINE-404", "Unknown line", bd("1"), bd("100.00"), bd("100.00"))
                ), bd("1200.00"), bd("216.00"), bd("1416.00"));

        var result = engine.evaluate(invoice, false);
        assertEquals(CaseStatus.ON_HOLD, result.status());
        assertTrue(result.checks().stream().anyMatch(check -> check.code().equals("RECEIPT_QUANTITY")
                && check.outcome().name().equals("ON_HOLD")));
    }

    @Test
    void syntheticFixtureLookupsIgnoreIdentifierCase() {
        var result = engine.evaluate(invoice("INV-CASE", "v-100", "po-1001", "INR", "line-1",
                "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00"), false);
        assertEquals(CaseStatus.READY_FOR_REVIEW, result.status());
    }

    @Test
    void arithmeticMismatchIsHeld() {
        var result = engine.evaluate(invoice("INV-TOTALS", "V-100", "PO-1001", "INR", "LINE-1",
                "10", "100.00", "1000.00", "999.00", "180.00", "1179.00"), false);
        assertEquals(CaseStatus.ON_HOLD, result.status());
    }

    @Test
    void zeroQuantityNeedsInformation() {
        var result = engine.evaluate(invoice("INV-ZERO", "V-100", "PO-1001", "INR", "LINE-1",
                "0", "100.00", "0.00", "0.00", "0.00", "0.00"), false);
        assertEquals(CaseStatus.NEEDS_INFORMATION, result.status());
    }

    public static InvoiceSubmissionRequest validInvoice() {
        return invoice("INV-100", "V-100", "PO-1001", "INR", "LINE-1",
                "10", "100.00", "1000.00", "1000.00", "180.00", "1180.00");
    }

    public static InvoiceSubmissionRequest invoice(
            String invoiceNumber,
            String vendorId,
            String poNumber,
            String currency,
            String poLineId,
            String quantity,
            String unitPrice,
            String lineAmount,
            String subtotal,
            String tax,
            String total
    ) {
        return new InvoiceSubmissionRequest(
                invoiceNumber,
                vendorId,
                poNumber,
                LocalDate.of(2026, 12, 1),
                currency,
                List.of(new InvoiceLineRequest(poLineId, "Synthetic line item", bd(quantity), bd(unitPrice), bd(lineAmount))),
                bd(subtotal), bd(tax), bd(total)
        );
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
