package tn.supcom.edusecure.crypto;

/**
 * Reserves a nonce for a given key. A distributed production implementation
 * must make this operation atomic across all instances.
 */
@FunctionalInterface
public interface NonceRegistry {

    boolean reserve(String keyId, byte[] nonce);
}
