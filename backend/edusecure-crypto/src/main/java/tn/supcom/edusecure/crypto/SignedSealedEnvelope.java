package tn.supcom.edusecure.crypto;

import javax.crypto.SealedObject;
import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/**
 * Persistable envelope produced with the JCA {@link java.security.SignedObject}
 * and {@link SealedObject} APIs.
 *
 * <p>The signed object is inside the sealed value. Key identifiers and
 * algorithms are authenticated as AES-GCM associated data.</p>
 */
public record SignedSealedEnvelope(
        int envelopeVersion,
        String encryptionAlgorithm,
        String signatureAlgorithm,
        String encryptionKeyId,
        String signingKeyId,
        byte[] nonce,
        SealedObject sealedObject
) implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    public static final int CURRENT_VERSION = 1;
    public static final String ENCRYPTION_ALGORITHM = "AES/GCM/NoPadding";
    public static final String SIGNATURE_ALGORITHM = "Ed25519";
    public static final int NONCE_LENGTH_BYTES = 12;

    public SignedSealedEnvelope {
        if (envelopeVersion != CURRENT_VERSION) {
            throw new IllegalArgumentException("Unknown signed/sealed envelope version");
        }
        if (!ENCRYPTION_ALGORITHM.equals(encryptionAlgorithm)) {
            throw new IllegalArgumentException("Invalid sealing algorithm");
        }
        if (!SIGNATURE_ALGORITHM.equals(signatureAlgorithm)) {
            throw new IllegalArgumentException("Invalid signature algorithm");
        }
        KeyIds.requireValid(encryptionKeyId);
        KeyIds.requireValid(signingKeyId);
        Objects.requireNonNull(nonce, "nonce");
        Objects.requireNonNull(sealedObject, "sealedObject");
        if (nonce.length != NONCE_LENGTH_BYTES) {
            throw new IllegalArgumentException("Invalid GCM nonce");
        }
        if (!ENCRYPTION_ALGORITHM.equals(sealedObject.getAlgorithm())) {
            throw new IllegalArgumentException("SealedObject algorithm mismatch");
        }
        nonce = nonce.clone();
    }

    @Override
    public byte[] nonce() {
        return nonce.clone();
    }
}
