package tn.supcom.edusecure.crypto;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serial;
import java.io.Serializable;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JavaObjectCryptographyServiceTest {

    private static final String ENCRYPTION_KEY_ID = "aes-object-2026-01";
    private static final String SIGNING_KEY_ID = "signing-object-2026-01";

    private DevelopmentKeyResolver<SecretKey> encryptionKeys;
    private DevelopmentKeyResolver<PrivateKey> privateKeys;
    private DevelopmentKeyResolver<PublicKey> publicKeys;
    private JavaObjectCryptographyService service;

    @BeforeEach
    void setUp() throws Exception {
        encryptionKeys = new DevelopmentKeyResolver<>();
        privateKeys = new DevelopmentKeyResolver<>();
        publicKeys = new DevelopmentKeyResolver<>();

        KeyGenerator aesGenerator = KeyGenerator.getInstance("AES");
        aesGenerator.init(256);
        encryptionKeys.put(ENCRYPTION_KEY_ID, aesGenerator.generateKey());

        KeyPair signingKeys = KeyPairGenerator.getInstance("Ed25519")
                .generateKeyPair();
        privateKeys.put(SIGNING_KEY_ID, signingKeys.getPrivate());
        publicKeys.put(SIGNING_KEY_ID, signingKeys.getPublic());

        service = newService(privateKeys, publicKeys);
    }

    @Test
    void shouldSignSealRecoverApplicationValue() {
        DocumentPayload payload = new DocumentPayload(
                "document-42", "course.pdf", new byte[]{1, 2, 3, 4});

        SignedSealedEnvelope envelope = service.protect(payload);
        DocumentPayload recovered = service.recover(envelope, DocumentPayload.class);

        assertEquals(payload.documentId(), recovered.documentId());
        assertEquals(payload.filename(), recovered.filename());
        assertArrayEquals(payload.content(), recovered.content());
        assertEquals(ENCRYPTION_KEY_ID, envelope.encryptionKeyId());
        assertEquals(SIGNING_KEY_ID, envelope.signingKeyId());
        assertEquals(SignedSealedEnvelope.ENCRYPTION_ALGORITHM,
                envelope.sealedObject().getAlgorithm());
    }

    @Test
    void shouldUseAUniqueGcmNonceForEachSealedObject() {
        DocumentPayload payload = payload();

        SignedSealedEnvelope first = service.protect(payload);
        SignedSealedEnvelope second = service.protect(payload);

        assertNotEquals(
                java.util.HexFormat.of().formatHex(first.nonce()),
                java.util.HexFormat.of().formatHex(second.nonce()));
    }

    @Test
    void shouldRejectModifiedAuthenticatedMetadata() {
        encryptionKeys.put("aes-object-alias", encryptionKeys.resolve(ENCRYPTION_KEY_ID));
        SignedSealedEnvelope original = service.protect(payload());
        SignedSealedEnvelope tampered = new SignedSealedEnvelope(
                original.envelopeVersion(),
                original.encryptionAlgorithm(),
                original.signatureAlgorithm(),
                "aes-object-alias",
                original.signingKeyId(),
                original.nonce(),
                original.sealedObject());

        assertThrows(CryptoOperationException.class,
                () -> service.recover(tampered, DocumentPayload.class));
    }

    @Test
    void shouldRejectSignedObjectCreatedWithWrongPrivateKey() throws Exception {
        KeyPair wrongPair = KeyPairGenerator.getInstance("Ed25519")
                .generateKeyPair();
        DevelopmentKeyResolver<PrivateKey> wrongPrivateKeys =
                new DevelopmentKeyResolver<>();
        wrongPrivateKeys.put(SIGNING_KEY_ID, wrongPair.getPrivate());
        JavaObjectCryptographyService wrongSigner =
                newService(wrongPrivateKeys, publicKeys);

        SignedSealedEnvelope forged = wrongSigner.protect(payload());

        assertThrows(CryptoOperationException.class,
                () -> service.recover(forged, DocumentPayload.class));
    }

    @Test
    void shouldRejectWrongExpectedPayloadType() {
        SignedSealedEnvelope envelope = service.protect(payload());

        assertThrows(CryptoOperationException.class,
                () -> service.recover(envelope, String.class));
    }

    @Test
    void envelopeMustDefensivelyCopyNonce() {
        SignedSealedEnvelope envelope = service.protect(payload());
        byte[] exposedNonce = envelope.nonce();
        byte original = exposedNonce[0];
        exposedNonce[0] ^= 1;

        assertEquals(original, envelope.nonce()[0]);
    }

    @Test
    void shouldRecoverEnvelopeAfterPersistenceRoundTrip() throws Exception {
        SignedSealedEnvelope original = service.protect(payload());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(original);
        }

        SignedSealedEnvelope restored;
        try (ObjectInputStream input = new ObjectInputStream(
                new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = (SignedSealedEnvelope) input.readObject();
        }

        DocumentPayload recovered = service.recover(restored, DocumentPayload.class);
        assertEquals(payload().documentId(), recovered.documentId());
        assertArrayEquals(payload().content(), recovered.content());
    }

    private JavaObjectCryptographyService newService(
            DevelopmentKeyResolver<PrivateKey> signingPrivateKeys,
            DevelopmentKeyResolver<PublicKey> signingPublicKeys) {
        return new JavaObjectCryptographyService(
                encryptionKeys,
                signingPrivateKeys,
                signingPublicKeys,
                ENCRYPTION_KEY_ID,
                SIGNING_KEY_ID,
                new InMemoryNonceRegistry());
    }

    private static DocumentPayload payload() {
        return new DocumentPayload(
                "document-42", "course.pdf", new byte[]{1, 2, 3, 4});
    }

    private record DocumentPayload(
            String documentId,
            String filename,
            byte[] content
    ) implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;

        private DocumentPayload {
            content = content.clone();
        }

        @Override
        public byte[] content() {
            return content.clone();
        }
    }
}
