
package tn.supcom.edusecure.api;

import tn.supcom.edusecure.common.DocumentValidator;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import tn.supcom.edusecure.persistence.DocumentStore;
import tn.supcom.edusecure.persistence.MemoryDocumentStore;

public final class DocumentService {

    private final DocumentStore documents;

    public DocumentService() { this(new MemoryDocumentStore()); }
    public DocumentService(DocumentStore documents) { this.documents = documents; }

    public record DocumentRecord(
            UUID id,
            String filename,
            String sha256,
            long size
    ) {}

    public enum VerificationStatus {
        VALID,
        INVALID,
        NOT_FOUND
    }

    public DocumentRecord issue(String filename, byte[] content) {
        return issue(filename,content,documents::insert);
    }

    DocumentRecord issue(String filename, byte[] content, java.util.function.Consumer<DocumentStore.Entry> writer) {

        if (filename == null
                || filename.isBlank()
                || filename.length() > 255
                || filename.contains("/")
                || filename.contains("\\")
                || filename.contains("\r")
                || filename.contains("\n")) {
            throw new IllegalArgumentException(
                    "Invalid filename");
        }

        if (content == null
                || !DocumentValidator.isValidSize(content.length)) {
            throw new IllegalArgumentException(
                    "Invalid document size");
        }

        DocumentRecord record = new DocumentRecord(
                UUID.randomUUID(),
                filename,
                sha256(content),
                content.length
        );

        writer.accept(new DocumentStore.Entry(record.id(), record.filename(), record.sha256(), record.size()));

        return record;
    }

    public VerificationStatus verify(UUID id, byte[] content) {

        if (id == null
                || content == null
                || !DocumentValidator.isValidSize(content.length)) {
            throw new IllegalArgumentException(
                    "Invalid document");
        }

        DocumentStore.Entry record = documents.find(id);

        if (record == null) {
            return VerificationStatus.NOT_FOUND;
        }

        byte[] expected = HexFormat.of()
                .parseHex(record.sha256());

        byte[] actual = sha256Bytes(content);

        return MessageDigest.isEqual(expected, actual)
                ? VerificationStatus.VALID
                : VerificationStatus.INVALID;
    }

    private static String sha256(byte[] content) {
        return HexFormat.of()
                .formatHex(sha256Bytes(content));
    }

    private static byte[] sha256Bytes(byte[] content) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(content);

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(
                    "SHA-256 is unavailable", e);
        }
    }
}
