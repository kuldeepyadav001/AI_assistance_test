package ai.arena.apagent.cases;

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
    public InvoiceCase save(InvoiceCase invoiceCase) {
        cases.put(invoiceCase.id(), invoiceCase);
        return invoiceCase;
    }

    @Override
    public Optional<InvoiceCase> findById(String id) {
        return Optional.ofNullable(cases.get(id));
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
