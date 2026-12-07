package tn.supcom.edusecure.fingerprint;

import java.util.Objects;

public record FingerprintedPdf(byte[] content, String fingerprintValue,
                               int formatVersion) {

    public FingerprintedPdf {
        content = Objects.requireNonNull(content, "content").clone();
        if (fingerprintValue == null || fingerprintValue.isBlank()) {
            throw new IllegalArgumentException("fingerprintValue is required");
        }
    }

    @Override
    public byte[] content() {
        return content.clone();
    }
}
