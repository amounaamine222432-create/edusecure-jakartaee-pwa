package tn.supcom.edusecure.security;


import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

@ApplicationScoped
public class PasetoTokenVerifier {

    private static final byte[] HEADER =
            "v4.public.".getBytes(StandardCharsets.US_ASCII);
    private static final String ISSUER = "edusecure";
    private static final String AUDIENCE = "edusecure-api";
    static final Duration LIFETIME = Duration.ofMinutes(15);
    public static final long LIFETIME_SECONDS = LIFETIME.toSeconds();
    private static final long CLOCK_SKEW_SECONDS = 30;
    private static final int MAX_TOKEN_LENGTH = 8_192;

    private final PublicKey verificationKey;
    private final Clock clock;

    public PasetoTokenVerifier() {
        this(loadPublicKey(), Clock.systemUTC());
    }

    public PasetoTokenVerifier(PublicKey verificationKey, Clock clock) {
        this.verificationKey =
                java.util.Objects.requireNonNull(verificationKey);
        this.clock = java.util.Objects.requireNonNull(clock);
    }

    public UUID verify(String token) {
        if (token == null
                || token.length() > MAX_TOKEN_LENGTH
                || !token.startsWith("v4.public.")
                || token.indexOf('.', "v4.public.".length()) >= 0) {
            throw new InvalidPasetoTokenException();
        }
        String encodedPayload = token.substring("v4.public.".length());
        if (!encodedPayload.matches("[A-Za-z0-9_-]+")) {
            throw new InvalidPasetoTokenException();
        }
        try {
            byte[] payload = Base64.getUrlDecoder()
                    .decode(encodedPayload);
            if (payload.length <= 64) {
                throw new InvalidPasetoTokenException();
            }
            int messageLength = payload.length - 64;
            byte[] message = java.util.Arrays.copyOf(payload, messageLength);
            byte[] signature = java.util.Arrays.copyOfRange(
                    payload, messageLength, payload.length);
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(verificationKey);
            verifier.update(PasetoEncoding.preAuthenticationEncoding(
                    HEADER, message, new byte[0], new byte[0]));
            if (!verifier.verify(signature)) {
                throw new InvalidPasetoTokenException();
            }

            JsonObject claims = parseClaims(message);
            return verifyClaims(claims);
        } catch (InvalidPasetoTokenException exception) {
            throw exception;
        } catch (GeneralSecurityException | RuntimeException exception) {
            throw new InvalidPasetoTokenException();
        }
    }

    private UUID verifyClaims(JsonObject claims) {
        try {
            if (!ISSUER.equals(claims.getString("iss"))
                    || !AUDIENCE.equals(claims.getString("aud"))) {
                throw new InvalidPasetoTokenException();
            }
            UUID subject = UUID.fromString(claims.getString("sub"));
            UUID.fromString(claims.getString("jti"));
            long issuedAt = claims.getJsonNumber("iat").longValueExact();
            long expiresAt = claims.getJsonNumber("exp").longValueExact();
            long now = clock.instant().getEpochSecond();
            if (issuedAt < 0
                    || issuedAt > now + CLOCK_SKEW_SECONDS
                    || expiresAt <= now
                    || expiresAt <= issuedAt
                    || expiresAt - issuedAt > LIFETIME.toSeconds()) {
                throw new InvalidPasetoTokenException();
            }
            return subject;
        } catch (NullPointerException | IllegalStateException
                 | ArithmeticException | java.time.DateTimeException
                 | ClassCastException exception) {
            throw new InvalidPasetoTokenException();
        }
    }

    private static JsonObject parseClaims(byte[] message) {
        if (message.length > 4_096) {
            throw new InvalidPasetoTokenException();
        }
        try (JsonReader reader = Json.createReader(new ByteArrayInputStream(message))) {
            return reader.readObject();
        } catch (RuntimeException exception) {
            throw new InvalidPasetoTokenException();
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
        String value = System.getenv(environmentName);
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

}
