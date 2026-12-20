package ai.arena.apagent.agent.application;

import ai.arena.apagent.agent.domain.ToolCallTrace;
import ai.arena.apagent.agent.domain.ToolTraceStatus;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.finance.FinanceCatalog;
import ai.arena.apagent.finance.PurchaseOrder;
import ai.arena.apagent.finance.PurchaseOrderLine;
import ai.arena.apagent.finance.Vendor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/** Read-only tool set instantiated for one invoice case and discarded after that explanation. */
public final class CaseScopedFinanceTools {
    private static final int MAX_PO_LINES_IN_TOOL_OUTPUT = 20;
    private static final int MAX_TOOL_OUTPUT_CHARS = 2_000;

    private final FinanceCatalog financeCatalog;
    private final InvoiceSubmissionRequest invoice;
    private final List<ToolCallTrace> trace = Collections.synchronizedList(new ArrayList<>());

    public CaseScopedFinanceTools(FinanceCatalog financeCatalog, InvoiceSubmissionRequest invoice) {
        this.financeCatalog = financeCatalog;
        this.invoice = invoice;
    }

    @Tool(name = "lookup_vendor_record", description = "Read the approved vendor record for this invoice's vendor ID. This tool is read-only and case-scoped.")
    public String lookupVendorRecord(@ToolParam(description = "Vendor ID from the active invoice case") String vendorId) {
        return traced("lookup_vendor_record", () -> {
            if (!same(vendorId, invoice.vendorId())) {
                return new ToolResult(ToolTraceStatus.SCOPE_BLOCKED, "Vendor lookup blocked: the requested ID is outside this case.",
                        "Lookup blocked. This vendor ID is outside the active invoice case scope.");
            }
            Optional<Vendor> result = financeCatalog.findVendor(invoice.vendorId());
            if (result.isEmpty()) {
                return new ToolResult(ToolTraceStatus.NOT_FOUND, "No vendor record was found for the case vendor.",
                        "VENDOR:" + safe(vendorId) + " | found=false");
            }
            Vendor vendor = result.get();
            return new ToolResult(ToolTraceStatus.SUCCEEDED, "Vendor record read for " + vendor.id() + ".",
                    "VENDOR:" + vendor.id() + " | displayName=" + clipped(vendor.displayName(), 150)
                            + " | active=" + vendor.active());
        });
    }

    @Tool(name = "lookup_purchase_order", description = "Read the purchase order linked to this invoice case, including its vendor, currency, and PO line IDs. This tool is read-only and case-scoped.")
    public String lookupPurchaseOrder(@ToolParam(description = "PO number from the active invoice case") String purchaseOrderNumber) {
        return traced("lookup_purchase_order", () -> {
            if (!same(purchaseOrderNumber, invoice.purchaseOrderNumber())) {
                return new ToolResult(ToolTraceStatus.SCOPE_BLOCKED, "PO lookup blocked: the requested PO is outside this case.",
                        "Lookup blocked. This PO is outside the active invoice case scope.");
            }
            Optional<PurchaseOrder> result = financeCatalog.findPurchaseOrder(invoice.purchaseOrderNumber());
            if (result.isEmpty()) {
                return new ToolResult(ToolTraceStatus.NOT_FOUND, "No PO record was found for the case purchase order.",
                        "PO:" + safe(purchaseOrderNumber) + " | found=false");
            }
            PurchaseOrder po = result.get();
            List<PurchaseOrderLine> poLines = po.lines() == null ? List.of() : po.lines();
            String lines = poLines.stream().limit(MAX_PO_LINES_IN_TOOL_OUTPUT)
                    .map(line -> clipped(line.poLineId(), 80) + " (" + clipped(line.description(), 120)
                            + ", unit price " + clipped(String.valueOf(line.unitPrice()), 80) + ")")
                    .reduce((left, right) -> left + "; " + right)
                    .orElse("none");
            String omitted = poLines.size() > MAX_PO_LINES_IN_TOOL_OUTPUT
                    ? "; additionalLinesOmitted=" + (poLines.size() - MAX_PO_LINES_IN_TOOL_OUTPUT) : "";
            return new ToolResult(ToolTraceStatus.SUCCEEDED, "PO record read for " + po.number() + ".",
                    "PO:" + po.number() + " | vendorId=" + po.vendorId() + " | currency=" + po.currencyCode()
                            + " | lines=" + lines + omitted);
        });
    }

    @Tool(name = "lookup_receipt_quantity", description = "Read received quantity for a PO line on this invoice case. The lookup is limited to the case PO and invoice lines and is read-only.")
    public String lookupReceiptQuantity(
            @ToolParam(description = "PO number from the active invoice case") String purchaseOrderNumber,
            @ToolParam(description = "PO line ID from one of the active invoice's lines") String poLineId
    ) {
        return traced("lookup_receipt_quantity", () -> {
            boolean invoiceLine = invoice.lines() != null && invoice.lines().stream()
                    .anyMatch(line -> line != null && same(line.poLineId(), poLineId));
            if (!same(purchaseOrderNumber, invoice.purchaseOrderNumber()) || !invoiceLine) {
                return new ToolResult(ToolTraceStatus.SCOPE_BLOCKED, "Receipt lookup blocked: the requested PO line is outside this case.",
                        "Lookup blocked. This PO or PO line is outside the active invoice case scope.");
            }
            Optional<PurchaseOrder> purchaseOrder = financeCatalog.findPurchaseOrder(invoice.purchaseOrderNumber());
            if (purchaseOrder.isEmpty()) {
                return new ToolResult(ToolTraceStatus.NOT_FOUND, "No PO record was found for the case purchase order.",
                        "PO:" + safe(purchaseOrderNumber) + " | found=false");
            }
            List<PurchaseOrderLine> poLines = purchaseOrder.get().lines() == null
                    ? List.of() : purchaseOrder.get().lines();
            Optional<PurchaseOrderLine> poLine = poLines.stream()
                    .filter(line -> same(line.poLineId(), poLineId)).findFirst();
            if (poLine.isEmpty()) {
                return new ToolResult(ToolTraceStatus.NOT_FOUND, "The PO line was not found on the case purchase order.",
                        "PO_LINE:" + safe(poLineId) + " | found=false");
            }
            String canonicalPoNumber = purchaseOrder.get().number();
            String canonicalLineId = poLine.get().poLineId();
            var received = financeCatalog.findReceivedQuantity(canonicalPoNumber, canonicalLineId);
            String receiptRef = "RECEIPT:" + normalize(canonicalPoNumber) + ":" + normalize(canonicalLineId);
            if (received.isEmpty()) {
                return new ToolResult(ToolTraceStatus.NOT_FOUND, "No receipt quantity was found for " + safe(poLineId) + ".",
                        receiptRef + " | found=false");
            }
            return new ToolResult(ToolTraceStatus.SUCCEEDED, "Receipt quantity read for " + safe(poLineId) + ".",
                    receiptRef + " | receivedQuantity=" + clipped(received.get().toString(), 80));
        });
    }

    public List<ToolCallTrace> trace() {
        synchronized (trace) {
            return List.copyOf(trace);
        }
    }

    private String traced(String name, Supplier<ToolResult> lookup) {
        long startedAt = System.nanoTime();
        ToolResult result;
        try {
            result = lookup.get();
        } catch (RuntimeException exception) {
            result = new ToolResult(ToolTraceStatus.FAILED, "Finance evidence lookup failed.",
                    "The read-only evidence lookup failed; use the deterministic checks and report the evidence as unavailable.");
        }
        long elapsedMillis = Math.max(0, (System.nanoTime() - startedAt) / 1_000_000L);
        trace.add(new ToolCallTrace(name, result.status(), elapsedMillis, result.summary()));
        return bounded(result.modelOutput());
    }

    private static String bounded(String value) {
        return clipped(value, MAX_TOOL_OUTPUT_CHARS);
    }

    private static String clipped(String value, int maxChars) {
        if (value == null || value.length() <= maxChars) {
            return value;
        }
        if (maxChars <= 3) {
            return value.substring(0, Math.max(0, maxChars));
        }
        return value.substring(0, maxChars - 3) + "...";
    }

    private static boolean same(String left, String right) {
        return left != null && right != null && normalize(left).equals(normalize(right));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private static String safe(String value) {
        return value == null ? "(missing)" : value.trim();
    }

    private record ToolResult(ToolTraceStatus status, String summary, String modelOutput) {
    }
}
