package tn.supcom.edusecure.crypto;

import java.security.Key;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * In-memory provider intended for tests and local development.
 *
 * <p>It does not encrypt keys in memory and provides no access control,
 * auditing, or secure persistence. It must never be used as a production
 * vault. Create a separate instance for each key usage.</p>
 */
public final class DevelopmentKeyResolver<K extends Key>
        implements KeyResolver<K> {

    private final ConcurrentMap<String, K> keys = new ConcurrentHashMap<>();

    public void put(String keyId, K key) {
        keys.put(KeyIds.requireValid(keyId), Objects.requireNonNull(key, "key"));
    }

    public void remove(String keyId) {
        keys.remove(KeyIds.requireValid(keyId));
    }

    @Override
    public K resolve(String keyId) {
        K key = keys.get(KeyIds.requireValid(keyId));
        if (key == null) {
            throw new CryptoOperationException("Unknown key: " + keyId);
        }
        return key;
    }
}
