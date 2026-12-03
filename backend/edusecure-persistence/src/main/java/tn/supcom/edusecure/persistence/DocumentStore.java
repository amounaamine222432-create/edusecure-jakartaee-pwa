package tn.supcom.edusecure.persistence;
import java.util.UUID;
public interface DocumentStore {
    record Entry(
        UUID id,
        UUID ownerId,
        String filename,
        String sha256,
        long size
    ) {}
    void insert(Entry entry);
    Entry find(UUID id);
}
