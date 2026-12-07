package tn.supcom.edusecure.crypto;

import javax.crypto.Cipher;
import javax.crypto.SealedObject;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.io.IOException;
import java.io.Serializable;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.SignatureException;
import java.security.SignedObject;
import java.security.interfaces.EdECKey;
import java.util.Objects;

/**
 * Signs serializable Java values with {@link SignedObject}, then seals the
 * signed value with {@link SealedObject} and AES-256-GCM.
 *
 * <p>This service is intended for application-owned, versioned value types.
 * Java serialization must not be used as a general-purpose interchange format
 * for arbitrary untrusted object graphs.</p>
 */
public final class JavaObjectCryptographyService {

    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int MAX_NONCE_ATTEMPTS = 16;
    private static final byte[] AAD_DOMAIN =
            "EDUSECURE-SIGNED-SEALED-V1".getBytes(StandardCharsets.US_ASCII);

    private final KeyResolver<SecretKey> encryptionKeyResolver;
    private final KeyResolver<PrivateKey> privateKeyResolver;
    private final KeyResolver<PublicKey> publicKeyResolver;
    private final String activeEncryptionKeyId;
    private final String activeSigningKeyId;
    private final NonceRegistry nonceRegistry;
    private final SecureRandom secureRandom;

    public JavaObjectCryptographyService(
            KeyResolver<SecretKey> encryptionKeyResolver,
            KeyResolver<PrivateKey> privateKeyResolver,
            KeyResolver<PublicKey> publicKeyResolver,
            String activeEncryptionKeyId,
            String activeSigningKeyId,
            NonceRegistry nonceRegistry) {
        this(encryptionKeyResolver, privateKeyResolver, publicKeyResolver,
                activeEncryptionKeyId, activeSigningKeyId, nonceRegistry,
                new SecureRandom());
    }

    JavaObjectCryptographyService(
            KeyResolver<SecretKey> encryptionKeyResolver,
            KeyResolver<PrivateKey> privateKeyResolver,
            KeyResolver<PublicKey> publicKeyResolver,
            String activeEncryptionKeyId,
            String activeSigningKeyId,
            NonceRegistry nonceRegistry,
            SecureRandom secureRandom) {
        this.encryptionKeyResolver = Objects.requireNonNull(
                encryptionKeyResolver, "encryptionKeyResolver");
        this.privateKeyResolver = Objects.requireNonNull(
                privateKeyResolver, "privateKeyResolver");
        this.publicKeyResolver = Objects.requireNonNull(
                publicKeyResolver, "publicKeyResolver");
        this.activeEncryptionKeyId = KeyIds.requireValid(activeEncryptionKeyId);
        this.activeSigningKeyId = KeyIds.requireValid(activeSigningKeyId);
        this.nonceRegistry = Objects.requireNonNull(nonceRegistry, "nonceRegistry");
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom");
    }

    /** Signs and then encrypts an application-owned serializable value. */
    public SignedSealedEnvelope protect(Serializable value) {
        Objects.requireNonNull(value, "value");
        SecretKey encryptionKey = resolveAes256Key(activeEncryptionKeyId);
        PrivateKey signingKey = requireEd25519(
                privateKeyResolver.resolve(activeSigningKeyId), "private");
        byte[] nonce = newNonce();

        try {
            Signature signature = Signature.getInstance(
                    SignedSealedEnvelope.SIGNATURE_ALGORITHM);
            SignedObject signedObject = new SignedObject(value, signingKey, signature);

            Cipher cipher = Cipher.getInstance(
                    SignedSealedEnvelope.ENCRYPTION_ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey,
                    new GCMParameterSpec(GCM_TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(aad(
                    SignedSealedEnvelope.CURRENT_VERSION,
                    SignedSealedEnvelope.ENCRYPTION_ALGORITHM,
                    SignedSealedEnvelope.SIGNATURE_ALGORITHM,
                    activeEncryptionKeyId,
                    activeSigningKeyId));
            SealedObject sealedObject = new SealedObject(signedObject, cipher);

            return new SignedSealedEnvelope(
                    SignedSealedEnvelope.CURRENT_VERSION,
                    SignedSealedEnvelope.ENCRYPTION_ALGORITHM,
                    SignedSealedEnvelope.SIGNATURE_ALGORITHM,
                    activeEncryptionKeyId,
                    activeSigningKeyId,
                    nonce,
                    sealedObject);
        } catch (GeneralSecurityException | IOException exception) {
            throw new CryptoOperationException(
                    "SignedObject/SealedObject protection failed", exception);
        }
    }

    /**
     * Decrypts, verifies, and returns a value of the expected application type.
     * The payload held by {@code SignedObject} is not deserialized until after
     * its Ed25519 signature has been verified.
     */
    public <T> T recover(SignedSealedEnvelope envelope, Class<T> expectedType) {
        Objects.requireNonNull(envelope, "envelope");
        Objects.requireNonNull(expectedType, "expectedType");
        SecretKey encryptionKey = resolveAes256Key(envelope.encryptionKeyId());

        try {
            Cipher cipher = Cipher.getInstance(envelope.encryptionAlgorithm());
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey,
                    new GCMParameterSpec(GCM_TAG_LENGTH_BITS, envelope.nonce()));
            cipher.updateAAD(aad(
                    envelope.envelopeVersion(),
                    envelope.encryptionAlgorithm(),
                    envelope.signatureAlgorithm(),
                    envelope.encryptionKeyId(),
                    envelope.signingKeyId()));

            Object decrypted = envelope.sealedObject().getObject(cipher);
            if (!(decrypted instanceof SignedObject signedObject)) {
                throw new CryptoOperationException(
                        "SealedObject does not contain a SignedObject");
            }

            PublicKey verificationKey = requireEd25519(
                    publicKeyResolver.resolve(envelope.signingKeyId()), "public");
            Signature verifier = Signature.getInstance(envelope.signatureAlgorithm());
            if (!signedObject.verify(verificationKey, verifier)) {
                throw new CryptoOperationException("Invalid SignedObject signature");
            }

            Object payload = signedObject.getObject();
            if (!expectedType.isInstance(payload)) {
                throw new CryptoOperationException(
                        "SignedObject contains an unexpected payload type");
            }
            return expectedType.cast(payload);
        } catch (SignatureException exception) {
            throw new CryptoOperationException("Invalid SignedObject signature", exception);
        } catch (GeneralSecurityException | IOException | ClassNotFoundException exception) {
            throw new CryptoOperationException(
                    "SignedObject/SealedObject recovery failed", exception);
        }
    }

    private byte[] newNonce() {
        for (int attempt = 0; attempt < MAX_NONCE_ATTEMPTS; attempt++) {
            byte[] nonce = new byte[SignedSealedEnvelope.NONCE_LENGTH_BYTES];
            secureRandom.nextBytes(nonce);
            if (nonceRegistry.reserve(activeEncryptionKeyId, nonce)) {
                return nonce;
            }
        }
        throw new CryptoOperationException("Unable to reserve a unique GCM nonce");
    }

    private SecretKey resolveAes256Key(String keyId) {
        SecretKey key = encryptionKeyResolver.resolve(KeyIds.requireValid(keyId));
        if (key == null || !"AES".equalsIgnoreCase(key.getAlgorithm())) {
            throw new CryptoOperationException("AES key is unavailable or invalid");
        }
        byte[] encoded = key.getEncoded();
        if (encoded == null || encoded.length != 32) {
            throw new CryptoOperationException("A 256-bit AES key is required");
        }
        return key;
    }

    private static <K extends java.security.Key> K requireEd25519(K key, String kind) {
        if (!(key instanceof EdECKey edEcKey)
                || !SignedSealedEnvelope.SIGNATURE_ALGORITHM.equals(
                edEcKey.getParams().getName())) {
            throw new CryptoOperationException(
                    "Ed25519 " + kind + " key is unavailable or invalid");
        }
        return key;
    }

    private static byte[] aad(int version,
                              String encryptionAlgorithm,
                              String signatureAlgorithm,
                              String encryptionKeyId,
                              String signingKeyId) {
        byte[] encryptionAlgorithmBytes = utf8(encryptionAlgorithm);
        byte[] signatureAlgorithmBytes = utf8(signatureAlgorithm);
        byte[] encryptionKeyIdBytes = utf8(KeyIds.requireValid(encryptionKeyId));
        byte[] signingKeyIdBytes = utf8(KeyIds.requireValid(signingKeyId));
        return ByteBuffer.allocate(
                        4 + AAD_DOMAIN.length + 4
                                + 4 + encryptionAlgorithmBytes.length
                                + 4 + signatureAlgorithmBytes.length
                                + 4 + encryptionKeyIdBytes.length
                                + 4 + signingKeyIdBytes.length)
                .putInt(AAD_DOMAIN.length).put(AAD_DOMAIN)
                .putInt(version)
                .putInt(encryptionAlgorithmBytes.length).put(encryptionAlgorithmBytes)
                .putInt(signatureAlgorithmBytes.length).put(signatureAlgorithmBytes)
                .putInt(encryptionKeyIdBytes.length).put(encryptionKeyIdBytes)
                .putInt(signingKeyIdBytes.length).put(signingKeyIdBytes)
                .array();
    }

    private static byte[] utf8(String value) {
        return Objects.requireNonNull(value, "AAD value").getBytes(StandardCharsets.UTF_8);
    }
}
