package ai.arena.apagent.triage;

import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.CheckOutcome;
import ai.arena.apagent.cases.api.InvoiceLineRequest;
import ai.arena.apagent.cases.api.InvoiceSubmissionRequest;
import ai.arena.apagent.cases.domain.RuleCheck;
import ai.arena.apagent.finance.FinanceCatalog;
import ai.arena.apagent.finance.PurchaseOrder;
import ai.arena.apagent.finance.PurchaseOrderLine;
import ai.arena.apagent.finance.Vendor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Component
public class InvoiceTriageEngine {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal DEFAULT_DEMO_PRICE_TOLERANCE = new BigDecimal("0.0100");

    private final FinanceCatalog financeCatalog;
    private final BigDecimal demoPriceTolerance;
    private final String ruleVersion;
    private final String priceToleranceSource;

    @Autowired
    public InvoiceTriageEngine(
            FinanceCatalog financeCatalog,
            @Value("${ap-agent.triage.demo-price-tolerance:0.0100}") BigDecimal demoPriceTolerance,
            @Value("${ap-agent.triage.rule-version:synthetic-ap-rules-v1}") String ruleVersion,
            @Value("${ap-agent.triage.price-tolerance-source:ap-agent.triage.demo-price-tolerance (synthetic demo configuration; not company policy)}") String priceToleranceSource
    ) {
        if (demoPriceTolerance == null || demoPriceTolerance.signum() < 0
                || demoPriceTolerance.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Synthetic demo price tolerance must be between 0 and 1.");
        }
        this.financeCatalog = financeCatalog;
        this.demoPriceTolerance = demoPriceTolerance;
        this.ruleVersion = ruleVersion == null || ruleVersion.isBlank() ? "synthetic-ap-rules-v1" : ruleVersion.trim();
        this.priceToleranceSource = priceToleranceSource == null || priceToleranceSource.isBlank()
                ? "ap-agent.triage.demo-price-tolerance (synthetic demo configuration; not company policy)"
                : priceToleranceSource.trim();
    }

    public InvoiceTriageEngine(FinanceCatalog financeCatalog, BigDecimal demoPriceTolerance) {
        this(financeCatalog, demoPriceTolerance, "synthetic-ap-rules-v1",
                "ap-agent.triage.demo-price-tolerance (synthetic demo configuration; not company policy)");
    }

    public InvoiceTriageEngine(FinanceCatalog financeCatalog) {
        this(financeCatalog, DEFAULT_DEMO_PRICE_TOLERANCE);
    }

    public String ruleVersion() {
        return ruleVersion;
    }

    public String catalogVersion() {
        return financeCatalog.version();
    }

    public BigDecimal demoPriceTolerance() {
        return demoPriceTolerance;
    }

    public String priceToleranceSource() {
        return priceToleranceSource;
    }

    public TriageResult evaluate(InvoiceSubmissionRequest invoice, boolean duplicate) {
        var checks = new ArrayList<RuleCheck>();
        if (invoice == null) {
            add(checks, "INVOICE_FIELDS", CheckOutcome.NEEDS_INFORMATION,
                    "Invoice data is missing.", List.of("INVOICE"));
            return result(checks);
        }

        boolean identityPresent = hasText(invoice.vendorId()) && hasText(invoice.invoiceNumber());
        boolean headerComplete = hasText(invoice.invoiceNumber())
                && hasText(invoice.vendorId())
                && hasText(invoice.purchaseOrderNumber())
                && invoice.invoiceDate() != null
                && hasText(invoice.currencyCode());
        add(checks, "REQUIRED_FIELDS", headerComplete ? CheckOutcome.PASS : CheckOutcome.NEEDS_INFORMATION,
                headerComplete ? "Required invoice header fields are present."
                        : "Provide invoice number, vendor, PO number, invoice date, and currency.",
                List.of("INVOICE"));

        if (!identityPresent) {
            add(checks, "DUPLICATE_CHECK", CheckOutcome.NEEDS_INFORMATION,
                    "Duplicate check needs a vendor ID and invoice number.", List.of("INVOICE"));
        } else if (duplicate) {
            add(checks, "DUPLICATE_CHECK", CheckOutcome.ON_HOLD,
                    "A case already exists for this vendor and normalized invoice number.",
                    List.of("INVOICE", "CASE_HISTORY"));
        } else {
            add(checks, "DUPLICATE_CHECK", CheckOutcome.PASS,
                    "No matching vendor/invoice-number duplicate was found.", List.of("INVOICE", "CASE_HISTORY"));
        }

        checkAmountsAndLines(invoice, checks);
        Optional<Vendor> vendor = checkVendor(invoice, checks);
        Optional<PurchaseOrder> purchaseOrder = checkPurchaseOrder(invoice, checks, vendor);
        if (purchaseOrder.isPresent()) {
            checkCurrency(invoice, purchaseOrder.get(), checks);
            checkLinesAgainstPurchaseOrder(invoice, purchaseOrder.get(), checks);
        }
        return result(checks);
    }

    private void checkAmountsAndLines(InvoiceSubmissionRequest invoice, List<RuleCheck> checks) {
        boolean hasLines = invoice.lines() != null && !invoice.lines().isEmpty();
        boolean lineInputsValid = hasLines;
        if (hasLines) {
            for (InvoiceLineRequest line : invoice.lines()) {
                if (line == null || !hasText(line.poLineId()) || line.quantity() == null
                        || line.unitPrice() == null || line.lineAmount() == null
                        || line.quantity().compareTo(BigDecimal.ZERO) <= 0
                        || line.unitPrice().compareTo(BigDecimal.ZERO) <= 0
                        || line.lineAmount().compareTo(BigDecimal.ZERO) <= 0) {
                    lineInputsValid = false;
                    break;
                }
            }
        }
        add(checks, "LINE_INPUT", lineInputsValid ? CheckOutcome.PASS : CheckOutcome.NEEDS_INFORMATION,
                lineInputsValid ? "Invoice line values are present and positive."
                        : "Provide at least one line with a PO line ID, positive quantity, unit price, and line amount.",
                List.of("INVOICE"));

        boolean headerAmountsPresent = invoice.subtotal() != null && invoice.taxAmount() != null
                && invoice.totalAmount() != null
                && invoice.subtotal().compareTo(BigDecimal.ZERO) > 0
                && invoice.taxAmount().compareTo(BigDecimal.ZERO) >= 0
                && invoice.totalAmount().compareTo(BigDecimal.ZERO) > 0;
        if (!headerAmountsPresent) {
            add(checks, "HEADER_TOTALS", CheckOutcome.NEEDS_INFORMATION,
                    "Provide positive subtotal/total values and a non-negative tax amount.", List.of("INVOICE"));
        } else if (lineInputsValid) {
            BigDecimal lineSum = invoice.lines().stream()
                    .map(InvoiceLineRequest::lineAmount)
                    .map(InvoiceTriageEngine::money)
                    .reduce(ZERO, BigDecimal::add);
            boolean subtotalMatches = money(invoice.subtotal()).compareTo(lineSum) == 0;
            boolean totalMatches = money(invoice.totalAmount())
                    .compareTo(money(invoice.subtotal()).add(money(invoice.taxAmount()))) == 0;
            boolean totalsMatch = subtotalMatches && totalMatches;
            add(checks, "HEADER_TOTALS", totalsMatch ? CheckOutcome.PASS : CheckOutcome.ON_HOLD,
                    totalsMatch ? "Subtotal and total reconcile to the invoice lines and tax."
                            : "Invoice totals do not reconcile: subtotal must equal line amounts and total must equal subtotal plus tax.",
                    List.of("INVOICE"));
        } else {
            add(checks, "HEADER_TOTALS", CheckOutcome.NEEDS_INFORMATION,
                    "Header totals cannot be checked until valid invoice lines are supplied.", List.of("INVOICE"));
        }

        if (lineInputsValid) {
            boolean arithmeticMatches = invoice.lines().stream().allMatch(line -> {
                BigDecimal calculated = line.quantity().multiply(line.unitPrice()).setScale(2, RoundingMode.HALF_UP);
                return money(line.lineAmount()).compareTo(calculated) == 0;
            });
            add(checks, "LINE_ARITHMETIC", arithmeticMatches ? CheckOutcome.PASS : CheckOutcome.ON_HOLD,
                    arithmeticMatches ? "Each line amount equals quantity multiplied by invoice unit price."
                            : "At least one line amount does not equal quantity multiplied by invoice unit price.",
                    List.of("INVOICE"));
        } else {
            add(checks, "LINE_ARITHMETIC", CheckOutcome.NEEDS_INFORMATION,
                    "Line arithmetic cannot be checked until complete line values are supplied.", List.of("INVOICE"));
        }
    }

    private Optional<Vendor> checkVendor(InvoiceSubmissionRequest invoice, List<RuleCheck> checks) {
        if (!hasText(invoice.vendorId())) {
            add(checks, "VENDOR_REFERENCE", CheckOutcome.NEEDS_INFORMATION,
                    "Vendor cannot be looked up without a vendor ID.", List.of("INVOICE"));
            return Optional.empty();
        }
        Optional<Vendor> vendor = financeCatalog.findVendor(invoice.vendorId());
        if (vendor.isEmpty()) {
            add(checks, "VENDOR_REFERENCE", CheckOutcome.NEEDS_INFORMATION,
                    "Vendor ID was not found in the approved vendor records.",
                    List.of("INVOICE", "VENDOR:" + invoice.vendorId()));
        } else if (!vendor.get().active()) {
            add(checks, "VENDOR_REFERENCE", CheckOutcome.ON_HOLD,
                    "Vendor is marked inactive in the approved vendor records.",
                    List.of("VENDOR:" + vendor.get().id()));
        } else {
            add(checks, "VENDOR_REFERENCE", CheckOutcome.PASS,
                    "Vendor exists and is active.", List.of("VENDOR:" + vendor.get().id()));
        }
        return vendor;
    }

    private Optional<PurchaseOrder> checkPurchaseOrder(
            InvoiceSubmissionRequest invoice,
            List<RuleCheck> checks,
            Optional<Vendor> vendor
    ) {
        if (!hasText(invoice.purchaseOrderNumber())) {
            add(checks, "PO_REFERENCE", CheckOutcome.NEEDS_INFORMATION,
                    "PO cannot be looked up without a PO number.", List.of("INVOICE"));
            return Optional.empty();
        }
        Optional<PurchaseOrder> purchaseOrder = financeCatalog.findPurchaseOrder(invoice.purchaseOrderNumber());
        if (purchaseOrder.isEmpty()) {
            add(checks, "PO_REFERENCE", CheckOutcome.NEEDS_INFORMATION,
                    "PO number was not found in the approved PO records.",
                    List.of("INVOICE", "PO:" + invoice.purchaseOrderNumber()));
        } else if (vendor.isPresent() && !purchaseOrder.get().vendorId().equalsIgnoreCase(vendor.get().id())) {
            add(checks, "PO_REFERENCE", CheckOutcome.ON_HOLD,
                    "PO vendor does not match the invoice vendor.",
                    List.of("VENDOR:" + vendor.get().id(), "PO:" + purchaseOrder.get().number()));
        } else if (hasText(invoice.vendorId()) && !purchaseOrder.get().vendorId().equalsIgnoreCase(invoice.vendorId().trim())) {
            add(checks, "PO_REFERENCE", CheckOutcome.ON_HOLD,
                    "PO vendor does not match the invoice vendor.",
                    List.of("INVOICE", "PO:" + purchaseOrder.get().number()));
        } else {
            add(checks, "PO_REFERENCE", CheckOutcome.PASS,
                    "PO exists and is linked to the invoice vendor.", List.of("PO:" + purchaseOrder.get().number()));
        }
        return purchaseOrder;
    }

    private void checkCurrency(InvoiceSubmissionRequest invoice, PurchaseOrder purchaseOrder, List<RuleCheck> checks) {
        if (!hasText(invoice.currencyCode())) {
            add(checks, "CURRENCY_MATCH", CheckOutcome.NEEDS_INFORMATION,
                    "Currency cannot be compared until the invoice currency is supplied.",
                    List.of("INVOICE", "PO:" + purchaseOrder.number()));
            return;
        }
        boolean matches = purchaseOrder.currencyCode().equalsIgnoreCase(invoice.currencyCode().trim());
        add(checks, "CURRENCY_MATCH", matches ? CheckOutcome.PASS : CheckOutcome.ON_HOLD,
                matches ? "Invoice and PO currencies match."
                        : "Invoice currency differs from the PO currency; no conversion is performed.",
                List.of("INVOICE", "PO:" + purchaseOrder.number()));
    }

    private void checkLinesAgainstPurchaseOrder(
            InvoiceSubmissionRequest invoice,
            PurchaseOrder purchaseOrder,
            List<RuleCheck> checks
    ) {
        if (invoice.lines() == null || invoice.lines().isEmpty()) {
            add(checks, "PO_LINE_MATCH", CheckOutcome.NEEDS_INFORMATION,
                    "PO lines cannot be checked until invoice lines are supplied.", List.of("PO:" + purchaseOrder.number()));
            add(checks, "RECEIPT_QUANTITY", CheckOutcome.NEEDS_INFORMATION,
                    "Receipt quantities cannot be checked until invoice lines are supplied.", List.of("PO:" + purchaseOrder.number()));
            add(checks, "PRICE_TOLERANCE", CheckOutcome.NEEDS_INFORMATION,
                    "Price cannot be compared until invoice lines are supplied.", List.of("PO:" + purchaseOrder.number()));
            return;
        }

        boolean linesComplete = invoice.lines().stream().allMatch(line -> line != null
                && hasText(line.poLineId()) && line.quantity() != null && line.unitPrice() != null && line.lineAmount() != null);
        if (!linesComplete) {
            add(checks, "PO_LINE_MATCH", CheckOutcome.NEEDS_INFORMATION,
                    "PO line matching needs a PO line ID and complete invoice line values.", List.of("PO:" + purchaseOrder.number()));
            add(checks, "RECEIPT_QUANTITY", CheckOutcome.NEEDS_INFORMATION,
                    "Receipt quantities cannot be checked for incomplete invoice lines.", List.of("PO:" + purchaseOrder.number()));
            add(checks, "PRICE_TOLERANCE", CheckOutcome.NEEDS_INFORMATION,
                    "Price tolerance cannot be evaluated for incomplete invoice lines.", List.of("PO:" + purchaseOrder.number()));
            return;
        }

        boolean allLinesFound = true;
        boolean allReceiptsAvailable = true;
        boolean noOverReceipt = true;
        boolean knownPriceVarianceExceedsTolerance = false;
        Map<String, BigDecimal> invoicedQuantityByLine = new LinkedHashMap<>();
        Map<String, String> canonicalLineIds = new LinkedHashMap<>();
        var refs = new ArrayList<String>();
        refs.add("INVOICE");
        refs.add("PO:" + purchaseOrder.number());

        for (InvoiceLineRequest invoiceLine : invoice.lines()) {
            String lineId = invoiceLine.poLineId().trim();
            Optional<PurchaseOrderLine> poLine = purchaseOrder.lines().stream()
                    .filter(candidate -> candidate.poLineId().trim().equalsIgnoreCase(lineId))
                    .findFirst();
            if (poLine.isEmpty()) {
                allLinesFound = false;
                allReceiptsAvailable = false;
                continue;
            }

            String canonicalId = poLine.get().poLineId().trim();
            String normalizedId = canonicalId.toUpperCase(Locale.ROOT);
            canonicalLineIds.putIfAbsent(normalizedId, canonicalId);
            invoicedQuantityByLine.merge(normalizedId, invoiceLine.quantity(), BigDecimal::add);
            String evidenceRef = "PO_LINE:" + canonicalId;
            if (!refs.contains(evidenceRef)) {
                refs.add(evidenceRef);
            }
            String receiptRef = "RECEIPT:" + purchaseOrder.number().trim().toUpperCase(Locale.ROOT)
                    + ":" + canonicalId.trim().toUpperCase(Locale.ROOT);
            if (!refs.contains(receiptRef)) {
                refs.add(receiptRef);
            }

            BigDecimal expected = money(invoiceLine.quantity().multiply(poLine.get().unitPrice()));
            BigDecimal actual = money(invoiceLine.lineAmount());
            BigDecimal variance = actual.subtract(expected).abs();
            BigDecimal allowed = expected.abs().multiply(demoPriceTolerance);
            if (variance.compareTo(allowed) > 0) {
                knownPriceVarianceExceedsTolerance = true;
            }
        }

        for (var entry : invoicedQuantityByLine.entrySet()) {
            String canonicalId = canonicalLineIds.get(entry.getKey());
            Optional<BigDecimal> received = financeCatalog.findReceivedQuantity(purchaseOrder.number(), canonicalId);
            if (received.isEmpty()) {
                allReceiptsAvailable = false;
            } else if (entry.getValue().compareTo(received.get()) > 0) {
                noOverReceipt = false;
            }
        }

        CheckOutcome lineOutcome = allLinesFound ? CheckOutcome.PASS : CheckOutcome.NEEDS_INFORMATION;
        add(checks, "PO_LINE_MATCH", lineOutcome,
                allLinesFound ? "Every invoice line refers to a line on the PO."
                        : "At least one invoice PO line ID was not found on the PO.", refs);

        CheckOutcome receiptOutcome = !noOverReceipt ? CheckOutcome.ON_HOLD
                : !allReceiptsAvailable ? CheckOutcome.NEEDS_INFORMATION : CheckOutcome.PASS;
        String receiptMessage = !noOverReceipt
                ? "Combined invoiced quantity for at least one PO line exceeds the recorded received quantity."
                : !allReceiptsAvailable ? "Receipt evidence is missing for at least one PO line."
                : "Combined invoiced quantities do not exceed the recorded received quantities.";
        add(checks, "RECEIPT_QUANTITY", receiptOutcome, receiptMessage, refs);

        CheckOutcome priceOutcome = knownPriceVarianceExceedsTolerance ? CheckOutcome.ON_HOLD
                : !allLinesFound ? CheckOutcome.NEEDS_INFORMATION : CheckOutcome.PASS;
        String tolerancePercent = demoPriceTolerance.multiply(new BigDecimal("100"))
                .setScale(2, RoundingMode.HALF_UP).toPlainString();
        String priceMessage = knownPriceVarianceExceedsTolerance
                ? "At least one line price variance exceeds the synthetic " + tolerancePercent + "% tolerance."
                : !allLinesFound ? "Price cannot be compared for a PO line that was not found."
                : "All line price variances are within the synthetic " + tolerancePercent + "% tolerance.";
        add(checks, "PRICE_TOLERANCE", priceOutcome, priceMessage, refs);
    }

    private static TriageResult result(List<RuleCheck> checks) {
        boolean hasHold = checks.stream().anyMatch(check -> check.outcome() == CheckOutcome.ON_HOLD);
        boolean needsInfo = checks.stream().anyMatch(check -> check.outcome() == CheckOutcome.NEEDS_INFORMATION);
        CaseStatus status = hasHold ? CaseStatus.ON_HOLD
                : needsInfo ? CaseStatus.NEEDS_INFORMATION
                : CaseStatus.READY_FOR_REVIEW;
        return new TriageResult(status, checks);
    }

    private static void add(List<RuleCheck> checks, String code, CheckOutcome outcome, String message, List<String> refs) {
        checks.add(new RuleCheck(code, outcome, message, refs));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static BigDecimal money(BigDecimal value) {
        if (value == null) {
            return ZERO;
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
