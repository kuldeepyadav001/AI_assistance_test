package ai.arena.apagent.finance;

import java.math.BigDecimal;
import java.util.Optional;

public interface FinanceCatalog {
    Optional<Vendor> findVendor(String vendorId);

    Optional<PurchaseOrder> findPurchaseOrder(String purchaseOrderNumber);

    Optional<BigDecimal> findReceivedQuantity(String purchaseOrderNumber, String poLineId);
}
