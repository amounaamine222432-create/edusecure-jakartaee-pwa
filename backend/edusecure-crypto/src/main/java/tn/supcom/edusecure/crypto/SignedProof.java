package tn.supcom.edusecure.crypto;

import java.util.Objects;

/** Proof, key identifier, and detached Ed25519 signature. */
public record SignedProof(
        ProofMetadata proof,
        String algorithm,
        String keyId,
        byte[] signature
) {
    public static final String ALGORITHM = "Ed25519";
    public static final int SIGNATURE_LENGTH_BYTES = 64;

    public SignedProof {
        Objects.requireNonNull(proof, "proof");
        if (!ALGORITHM.equals(algorithm)) {
            throw new IllegalArgumentException("Invalid signature algorithm");
        }
        KeyIds.requireValid(keyId);
        Objects.requireNonNull(signature, "signature");
        if (signature.length != SIGNATURE_LENGTH_BYTES) {
            throw new IllegalArgumentException("Malformed Ed25519 signature");
        }
        signature = signature.clone();
    }

    @Override
    public byte[] signature() {
        return signature.clone();
    }
}
