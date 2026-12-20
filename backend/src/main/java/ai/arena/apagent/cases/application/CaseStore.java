package ai.arena.apagent.cases.application;

import ai.arena.apagent.cases.domain.InvoiceCase;
import java.util.List;
import java.util.Optional;

public interface CaseStore {
    InvoiceCase save(InvoiceCase invoiceCase);

    Optional<InvoiceCase> findById(String id);

    Optional<InvoiceCase> findByIdempotencyDigest(String digest);

    List<InvoiceCase> findAll();

    boolean existsByVendorInvoiceKey(String vendorInvoiceKey);
}
