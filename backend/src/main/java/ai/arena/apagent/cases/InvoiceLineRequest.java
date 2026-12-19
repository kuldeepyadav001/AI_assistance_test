package ai.arena.apagent.cases;

import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record InvoiceLineRequest(
        @Size(max = 80) String poLineId,
        @Size(max = 200) String description,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal lineAmount
) {
}
