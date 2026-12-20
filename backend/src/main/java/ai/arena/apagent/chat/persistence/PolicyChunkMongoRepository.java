package ai.arena.apagent.chat.persistence;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface PolicyChunkMongoRepository extends MongoRepository<PolicyChunkDocument, String> {
    List<PolicyChunkDocument> findBySourceVersionOrderByReference(String sourceVersion);
}
