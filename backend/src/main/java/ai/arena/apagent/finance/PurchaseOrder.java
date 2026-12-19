package ai.arena.apagent.finance;

import java.util.List;

public record PurchaseOrder(
        String number,
        String vendorId,
        String currencyCode,
        List<PurchaseOrderLine> lines
) {
    public PurchaseOrder {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
