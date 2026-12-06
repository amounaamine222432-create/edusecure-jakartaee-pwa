package tn.supcom.edusecure.security;

import tn.supcom.edusecure.common.SecretProvider;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.Json;
import jakarta.json.JsonObject;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

@ApplicationScoped
public class PasetoTokenService {

    private static final byte[] HEADER =
            "v4.public.".getBytes(StandardCharsets.US_ASCII);
    private static final String ISSUER = "edusecure";
    private static final String AUDIENCE = "edusecure-api";
    static final Duration LIFETIME = Duration.ofMinutes(15);
    public static final long LIFETIME_SECONDS = LIFETIME.toSeconds();

    private final PrivateKey signingKey;
    private final PublicKey verificationKey;
    private final Clock clock;
    private final PasetoTokenVerifier tokenVerifier;

    public PasetoTokenService() {
        this(loadPrivateKey(), loadPublicKey(), Clock.systemUTC());
    }

    public PasetoTokenService(PrivateKey signingKey,
                              PublicKey verificationKey,
                              Clock clock) {
        this.signingKey = java.util.Objects.requireNonNull(signingKey);
        this.verificationKey = java.util.Objects.requireNonNull(verificationKey);
        this.clock = java.util.Objects.requireNonNull(clock);
        verifyKeyPair();
        this.tokenVerifier = new PasetoTokenVerifier(
                this.verificationKey, this.clock);
    }

    public String issue(UUID subject) {
        Instant now = clock.instant();
        JsonObject claims = Json.createObjectBuilder()
                .add("iss", ISSUER)
                .add("aud", AUDIENCE)
                .add("sub", subject.toString())
                .add("jti", UUID.randomUUID().toString())
                .add("iat", now.getEpochSecond())
                .add("exp", now.plus(LIFETIME).getEpochSecond())
                .build();
        byte[] message = claims.toString().getBytes(StandardCharsets.UTF_8);

        try {
            Signature signer = Signature.getInstance("Ed25519");
            signer.initSign(signingKey);
            signer.update(preAuthenticationEncoding(
                    HEADER, message, new byte[0], new byte[0]));
            byte[] signature = signer.sign();
            byte[] payload = new byte[message.length + signature.length];
            System.arraycopy(message, 0, payload, 0, message.length);
            System.arraycopy(signature, 0, payload, message.length, signature.length);
            return "v4.public."
                    + Base64.getUrlEncoder().withoutPadding().encodeToString(payload);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to sign PASETO access token", exception);
        }
    }

    public UUID verify(String token) {
        return tokenVerifier.verify(token);
    }

    static byte[] preAuthenticationEncoding(byte[]... pieces) {
        return PasetoEncoding.preAuthenticationEncoding(pieces);
    }

    private static PrivateKey loadPrivateKey() {
        byte[] encoded = decodeKey("EDUSECURE_PASETO_PRIVATE_KEY");
        try {
            return KeyFactory.getInstance("Ed25519")
                    .generatePrivate(new PKCS8EncodedKeySpec(encoded));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "EDUSECURE_PASETO_PRIVATE_KEY is not a valid Ed25519 PKCS#8 key",
                    exception);
        } finally {
            java.util.Arrays.fill(encoded, (byte) 0);
        }
    }

    private static PublicKey loadPublicKey() {
        byte[] encoded = decodeKey("EDUSECURE_PASETO_PUBLIC_KEY");
        try {
            return KeyFactory.getInstance("Ed25519")
                    .generatePublic(new X509EncodedKeySpec(encoded));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "EDUSECURE_PASETO_PUBLIC_KEY is not a valid Ed25519 X.509 key",
                    exception);
        } finally {
            java.util.Arrays.fill(encoded, (byte) 0);
        }
    }

    private static byte[] decodeKey(String environmentName) {
        String value = "EDUSECURE_PASETO_PRIVATE_KEY".equals(environmentName)
                ? SecretProvider.required(
                        "paseto-private-key", environmentName)
                : System.getenv(environmentName);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(environmentName + " must be configured");
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(value);
            if (decoded.length < 32 || decoded.length > 256) {
                throw new IllegalArgumentException();
            }
            return decoded;
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    environmentName + " must be base64-encoded DER", exception);
        }
    }

    private void verifyKeyPair() {
        byte[] probe = "edusecure-paseto-key-check"
                .getBytes(StandardCharsets.US_ASCII);
        try {
            Signature signer = Signature.getInstance("Ed25519");
            signer.initSign(signingKey);
            signer.update(probe);
            byte[] signature = signer.sign();

            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(verificationKey);
            verifier.update(probe);
            if (!verifier.verify(signature)) {
                throw new IllegalStateException(
                        "PASETO signing and verification keys do not match");
            }
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "Invalid Ed25519 PASETO key pair", exception);
        }
    }
}
