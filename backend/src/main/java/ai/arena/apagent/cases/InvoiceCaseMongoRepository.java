package ai.arena.apagent.cases;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface InvoiceCaseMongoRepository extends MongoRepository<InvoiceCase, String> {
    boolean existsByVendorInvoiceKey(String vendorInvoiceKey);

    Optional<InvoiceCase> findByIdempotencyDigest(String idempotencyDigest);
}
