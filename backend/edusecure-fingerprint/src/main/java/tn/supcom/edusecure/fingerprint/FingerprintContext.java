package tn.supcom.edusecure.fingerprint;

import java.util.Objects;
import java.util.UUID;

public record FingerprintContext(UUID documentId, UUID distributionId) {

    public FingerprintContext {
        Objects.requireNonNull(documentId, "documentId");
        Objects.requireNonNull(distributionId, "distributionId");
    }
}
