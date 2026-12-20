package ai.arena.apagent.cases.persistence;

import ai.arena.apagent.cases.application.CaseStore;
import ai.arena.apagent.cases.domain.InvoiceCase;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
@Profile({"sandbox", "test"})
public class InMemoryCaseStore implements CaseStore {
    private final ConcurrentHashMap<String, InvoiceCase> cases = new ConcurrentHashMap<>();

    @Override
    public synchronized InvoiceCase save(InvoiceCase invoiceCase) {
        if (invoiceCase.idempotencyDigest() != null) {
            boolean digestUsedByAnotherCase = cases.values().stream()
                    .anyMatch(existing -> !existing.id().equals(invoiceCase.id())
                            && invoiceCase.idempotencyDigest().equals(existing.idempotencyDigest()));
            if (digestUsedByAnotherCase) {
                throw new org.springframework.dao.DuplicateKeyException("Idempotency key has already been stored.");
            }
        }
        cases.put(invoiceCase.id(), invoiceCase);
        return invoiceCase;
    }

    @Override
    public Optional<InvoiceCase> findById(String id) {
        return Optional.ofNullable(cases.get(id));
    }

    @Override
    public Optional<InvoiceCase> findByIdempotencyDigest(String digest) {
        if (digest == null || digest.isBlank()) {
            return Optional.empty();
        }
        return cases.values().stream()
                .filter(invoiceCase -> digest.equals(invoiceCase.idempotencyDigest()))
                .findFirst();
    }

    @Override
    public List<InvoiceCase> findAll() {
        return cases.values().stream()
                .sorted(Comparator.comparing(InvoiceCase::createdAt).reversed())
                .toList();
    }

    @Override
    public boolean existsByVendorInvoiceKey(String vendorInvoiceKey) {
        if (vendorInvoiceKey == null || vendorInvoiceKey.isBlank()) {
            return false;
        }
        return cases.values().stream().anyMatch(invoiceCase -> vendorInvoiceKey.equals(invoiceCase.vendorInvoiceKey()));
    }
}
