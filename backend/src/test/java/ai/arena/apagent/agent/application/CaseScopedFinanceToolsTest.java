package ai.arena.apagent.agent.application;

import ai.arena.apagent.agent.domain.ToolTraceStatus;
import ai.arena.apagent.cases.api.InvoiceLineRequest;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.finance.FinanceCatalog;
import ai.arena.apagent.finance.PurchaseOrder;
import ai.arena.apagent.finance.PurchaseOrderLine;
import ai.arena.apagent.finance.Vendor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CaseScopedFinanceToolsTest {
    private FinanceCatalog catalog;
    private InvoiceSubmissionRequest invoice;
    private CaseScopedFinanceTools tools;

    @BeforeEach
    void setUp() {
        catalog = mock(FinanceCatalog.class);
        invoice = new InvoiceSubmissionRequest("INV-1", "V-100", "PO-1001",
                LocalDate.of(2026, 12, 1), "INR",
                List.of(new InvoiceLineRequest("LINE-1", "Paper", bd("1"), bd("100"), bd("100"))),
                bd("100"), bd("0"), bd("100"));
        tools = new CaseScopedFinanceTools(catalog, invoice);
    }

    @Test
    void vendorLookupIsLimitedToCaseVendor() {
        String blocked = tools.lookupVendorRecord("V-200");

        assertTrue(blocked.contains("blocked"));
        assertEquals(ToolTraceStatus.SCOPE_BLOCKED, tools.trace().getFirst().status());
        verifyNoInteractions(catalog);
    }

    @Test
    void purchaseOrderLookupIsLimitedToCasePurchaseOrder() {
        String blocked = tools.lookupPurchaseOrder("PO-OTHER");

        assertTrue(blocked.contains("blocked"));
        assertEquals(ToolTraceStatus.SCOPE_BLOCKED, tools.trace().getFirst().status());
        verifyNoInteractions(catalog);
    }

    @Test
    void receiptLookupIsLimitedToCasePurchaseOrderAndInvoiceLine() {
        String wrongPo = tools.lookupReceiptQuantity("PO-OTHER", "LINE-1");
        String wrongLine = tools.lookupReceiptQuantity("PO-1001", "LINE-OTHER");

        assertTrue(wrongPo.contains("blocked"));
        assertTrue(wrongLine.contains("blocked"));
        assertEquals(2, tools.trace().size());
        assertTrue(tools.trace().stream().allMatch(trace -> trace.status() == ToolTraceStatus.SCOPE_BLOCKED));
        verifyNoInteractions(catalog);
    }

    @Test
    void validReadOnlyLookupsReturnEvidenceAndTrace() {
        when(catalog.findVendor("V-100")).thenReturn(Optional.of(new Vendor("V-100", "Northstar (synthetic)", true)));
        when(catalog.findPurchaseOrder("PO-1001")).thenReturn(Optional.of(new PurchaseOrder("PO-1001", "V-100", "INR",
                List.of(new PurchaseOrderLine("LINE-1", "Paper", bd("1"), bd("100"))))));
        when(catalog.findReceivedQuantity("PO-1001", "LINE-1")).thenReturn(Optional.of(bd("1")));

        String vendor = tools.lookupVendorRecord("V-100");
        String po = tools.lookupPurchaseOrder("PO-1001");
        String receipt = tools.lookupReceiptQuantity("PO-1001", "LINE-1");

        assertTrue(vendor.contains("active=true"));
        assertTrue(po.contains("currency=INR"));
        assertTrue(receipt.contains("receivedQuantity=1"));
        assertEquals(3, tools.trace().size());
        assertTrue(tools.trace().stream().allMatch(trace -> trace.status() == ToolTraceStatus.SUCCEEDED));
        verify(catalog).findVendor("V-100");
        verify(catalog, org.mockito.Mockito.times(2)).findPurchaseOrder("PO-1001");
        verify(catalog).findReceivedQuantity("PO-1001", "LINE-1");
    }

    @Test
    void purchaseOrderToolOutputHasLineAndCharacterBounds() {
        List<PurchaseOrderLine> manyShortLines = IntStream.range(0, 25)
                .mapToObj(index -> new PurchaseOrderLine("L" + index, "Paper", bd("1"), bd("10")))
                .toList();
        when(catalog.findPurchaseOrder("PO-1001")).thenReturn(Optional.of(
                new PurchaseOrder("PO-1001", "V-100", "INR", manyShortLines)));

        String omitted = tools.lookupPurchaseOrder("PO-1001");
        assertTrue(omitted.contains("additionalLinesOmitted=5"));

        List<PurchaseOrderLine> longDescriptions = IntStream.range(0, 25)
                .mapToObj(index -> new PurchaseOrderLine("L" + index, "x".repeat(5_000), bd("1"), bd("10")))
                .toList();
        when(catalog.findPurchaseOrder("PO-1001")).thenReturn(Optional.of(
                new PurchaseOrder("PO-1001", "V-100", "INR", longDescriptions)));
        String bounded = tools.lookupPurchaseOrder("PO-1001");
        assertEquals(2_000, bounded.length());
        assertTrue(bounded.endsWith("..."));
    }

    @Test
    void catalogFailureProducesUnavailableEvidenceInsteadOfEscaping() {
        when(catalog.findVendor("V-100")).thenThrow(new IllegalStateException("catalog secret"));

        String result = tools.lookupVendorRecord("V-100");

        assertTrue(result.contains("evidence lookup failed"));
        assertEquals(ToolTraceStatus.FAILED, tools.trace().getFirst().status());
        assertTrue(tools.trace().getFirst().resultSummary().contains("failed"));
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
