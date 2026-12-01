package tn.supcom.edusecure.crypto;

import java.util.Objects;

/**
 * Persistable AES-GCM envelope. It never contains the secret key.
 * The 128-bit GCM tag is appended to {@code ciphertextAndTag}.
 */
public record EncryptedDocument(
        int envelopeVersion,
        String algorithm,
        String keyId,
        String documentId,
        int documentVersion,
        byte[] nonce,
        byte[] ciphertextAndTag
) {
    public static final int CURRENT_VERSION = 1;
    public static final String ALGORITHM = "AES-256-GCM";
    public static final int NONCE_LENGTH_BYTES = 12;
    public static final int TAG_LENGTH_BYTES = 16;

    public EncryptedDocument {
        if (envelopeVersion != CURRENT_VERSION) {
            throw new IllegalArgumentException("Unknown envelope version");
        }
        if (!ALGORITHM.equals(algorithm)) {
            throw new IllegalArgumentException("Invalid envelope algorithm");
        }
        KeyIds.requireValid(keyId);
        if (documentId == null || documentId.isBlank()
                || documentId.length() > 255 || documentId.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Invalid document identifier");
        }
        if (documentVersion < 1) {
            throw new IllegalArgumentException("Invalid document version");
        }
        Objects.requireNonNull(nonce, "nonce");
        Objects.requireNonNull(ciphertextAndTag, "ciphertextAndTag");
        if (nonce.length != NONCE_LENGTH_BYTES) {
            throw new IllegalArgumentException("Invalid GCM nonce");
        }
        if (ciphertextAndTag.length < TAG_LENGTH_BYTES) {
            throw new IllegalArgumentException("Malformed GCM ciphertext");
        }
        nonce = nonce.clone();
        ciphertextAndTag = ciphertextAndTag.clone();
    }

    @Override
    public byte[] nonce() {
        return nonce.clone();
    }

    @Override
    public byte[] ciphertextAndTag() {
        return ciphertextAndTag.clone();
    }
}
