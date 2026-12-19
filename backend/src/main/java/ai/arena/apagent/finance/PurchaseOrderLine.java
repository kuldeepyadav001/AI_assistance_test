package ai.arena.apagent.finance;

import java.math.BigDecimal;

public record PurchaseOrderLine(
        String poLineId,
        String description,
        BigDecimal orderedQuantity,
        BigDecimal unitPrice
) {
}
