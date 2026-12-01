package tn.supcom.edusecure.crypto;

import java.security.Key;

/**
 * Boundary between cryptographic primitives and key storage.
 * A production implementation must delegate to a KMS/HSM or an
 * application vault appropriate for the key type.
 */
@FunctionalInterface
public interface KeyResolver<K extends Key> {

    K resolve(String keyId);
}
