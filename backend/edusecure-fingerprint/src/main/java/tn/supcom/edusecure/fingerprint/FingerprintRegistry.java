package tn.supcom.edusecure.fingerprint;

import java.util.UUID;

@FunctionalInterface
public interface FingerprintRegistry {

    Entry find(String fingerprintValue);

    record Entry(String fingerprintValue, UUID distributionId,
                 UUID documentId, UUID studentId, int formatVersion) {
    }
}
