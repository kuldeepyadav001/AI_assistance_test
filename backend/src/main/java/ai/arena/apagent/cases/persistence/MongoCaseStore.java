package ai.arena.apagent.cases.persistence;

import ai.arena.apagent.cases.application.CaseStore;
import ai.arena.apagent.cases.domain.InvoiceCase;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
@Profile("local")
public class MongoCaseStore implements CaseStore {
    private final InvoiceCaseMongoRepository repository;

    public MongoCaseStore(InvoiceCaseMongoRepository repository) {
        this.repository = repository;
    }

    @Override
    public InvoiceCase save(InvoiceCase invoiceCase) {
        return repository.save(invoiceCase);
    }

    @Override
    public Optional<InvoiceCase> findById(String id) {
        return repository.findById(id);
    }

    @Override
    public Optional<InvoiceCase> findByIdempotencyDigest(String digest) {
        return digest == null || digest.isBlank()
                ? Optional.empty()
                : repository.findByIdempotencyDigest(digest);
    }

    @Override
    public List<InvoiceCase> findAll() {
        return repository.findAll().stream()
                .sorted(Comparator.comparing(InvoiceCase::createdAt).reversed())
                .toList();
    }

    @Override
    public boolean existsByVendorInvoiceKey(String vendorInvoiceKey) {
        return vendorInvoiceKey != null && !vendorInvoiceKey.isBlank()
                && repository.existsByVendorInvoiceKey(vendorInvoiceKey);
    }
}
