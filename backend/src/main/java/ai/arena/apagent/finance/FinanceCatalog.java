package ai.arena.apagent.finance;

import java.math.BigDecimal;
import java.util.Optional;

public interface FinanceCatalog {
    /** Stable identifier for the fixture/source snapshot used to explain a case. */
    default String version() {
        return "catalog-version-unspecified";
    }

    Optional<Vendor> findVendor(String vendorId);

    Optional<PurchaseOrder> findPurchaseOrder(String purchaseOrderNumber);

    Optional<BigDecimal> findReceivedQuantity(String purchaseOrderNumber, String poLineId);
}
