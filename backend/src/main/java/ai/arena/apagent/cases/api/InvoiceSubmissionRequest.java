package ai.arena.apagent.cases.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record InvoiceSubmissionRequest(
        @Size(max = 60) String invoiceNumber,
        @Size(max = 40) String vendorId,
        @Size(max = 80) String purchaseOrderNumber,
        LocalDate invoiceDate,
        @Pattern(regexp = "(?i)^[A-Z]{3}$", message = "currencyCode must be a three-letter code")
        String currencyCode,
        @Size(max = 100, message = "An invoice may contain at most 100 lines")
        List<@Valid InvoiceLineRequest> lines,
        BigDecimal subtotal,
        BigDecimal taxAmount,
        BigDecimal totalAmount
) {
}
