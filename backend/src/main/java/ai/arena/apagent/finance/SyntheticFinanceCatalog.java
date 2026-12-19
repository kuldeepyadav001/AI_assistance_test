package ai.arena.apagent.finance;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Component
public class SyntheticFinanceCatalog implements FinanceCatalog {
    private final Map<String, Vendor> vendors = Map.of(
            "V-100", new Vendor("V-100", "Northstar Office Supply (synthetic)", true),
            "V-101", new Vendor("V-101", "Cedar Stationery (synthetic)", true),
            "V-200", new Vendor("V-200", "Archived Vendor (synthetic)", false)
    );

    private final Map<String, PurchaseOrder> purchaseOrders = Map.of(
            "PO-1001", new PurchaseOrder("PO-1001", "V-100", "INR", java.util.List.of(
                    new PurchaseOrderLine("LINE-1", "Printer paper", bd("10"), bd("100.00"))
            )),
            "PO-1002", new PurchaseOrder("PO-1002", "V-200", "INR", java.util.List.of(
                    new PurchaseOrderLine("LINE-1", "Printer paper", bd("10"), bd("100.00"))
            )),
            "PO-1003", new PurchaseOrder("PO-1003", "V-100", "INR", java.util.List.of(
                    new PurchaseOrderLine("LINE-3", "Toner cartridge", bd("10"), bd("100.00"))
            ))
    );

    private final Map<String, BigDecimal> receipts = Map.of(
            receiptKey("PO-1001", "LINE-1"), bd("10"),
            receiptKey("PO-1002", "LINE-1"), bd("10")
    );

    @Override
    public String version() {
        return "synthetic-catalog-v1";
    }

    @Override
    public Optional<Vendor> findVendor(String vendorId) {
        return Optional.ofNullable(vendorId == null ? null : vendors.get(normalize(vendorId)));
    }

    @Override
    public Optional<PurchaseOrder> findPurchaseOrder(String purchaseOrderNumber) {
        return Optional.ofNullable(purchaseOrderNumber == null ? null : purchaseOrders.get(normalize(purchaseOrderNumber)));
    }

    @Override
    public Optional<BigDecimal> findReceivedQuantity(String purchaseOrderNumber, String poLineId) {
        if (purchaseOrderNumber == null || poLineId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(receipts.get(receiptKey(purchaseOrderNumber, poLineId)));
    }

    private static String receiptKey(String poNumber, String lineId) {
        return normalize(poNumber) + ":" + normalize(lineId);
    }

    private static String normalize(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
