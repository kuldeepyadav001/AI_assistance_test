package ai.arena.apagent.cases;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface InvoiceCaseMongoRepository extends MongoRepository<InvoiceCase, String> {
    boolean existsByVendorInvoiceKey(String vendorInvoiceKey);
}
