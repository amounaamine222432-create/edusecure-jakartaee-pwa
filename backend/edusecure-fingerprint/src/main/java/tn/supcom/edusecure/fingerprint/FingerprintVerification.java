package tn.supcom.edusecure.fingerprint;

import java.util.Optional;

public record FingerprintVerification(
        FingerprintVerdict verdict,
        Optional<FingerprintRegistry.Entry> match) {

    public FingerprintVerification {
        if (verdict == null || match == null) {
            throw new IllegalArgumentException("Verdict and match are required");
        }
        if (verdict != FingerprintVerdict.IDENTIFIED && match.isPresent()) {
            throw new IllegalArgumentException("Only IDENTIFIED may disclose a match");
        }
    }

    static FingerprintVerification identified(FingerprintRegistry.Entry entry) {
        return new FingerprintVerification(
                FingerprintVerdict.IDENTIFIED, Optional.of(entry));
    }

    static FingerprintVerification unknown() {
        return new FingerprintVerification(
                FingerprintVerdict.UNKNOWN, Optional.empty());
    }

    static FingerprintVerification inconclusive() {
        return new FingerprintVerification(
                FingerprintVerdict.INCONCLUSIVE, Optional.empty());
    }
}
