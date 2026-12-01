package tn.supcom.edusecure.crypto;

/**
 * Fail-closed cryptographic operation error.
 *
 * <p>The message intentionally contains no key, document, or cryptographic
 * material.</p>
 */
public final class CryptoOperationException extends RuntimeException {

    public CryptoOperationException(String message) {
        super(message);
    }

    public CryptoOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}
