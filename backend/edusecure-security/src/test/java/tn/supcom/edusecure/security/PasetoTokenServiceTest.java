package tn.supcom.edusecure.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class PasetoTokenServiceTest {

    private final Instant issuedAt = Instant.parse("2026-12-01T12:00:00Z");
    private KeyPair keyPair;
    private PasetoTokenService tokenService;

    @BeforeEach
    void setUp() throws Exception {
        keyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        tokenService = new PasetoTokenService(
                keyPair.getPrivate(),
                keyPair.getPublic(),
                Clock.fixed(issuedAt, ZoneOffset.UTC));
    }

    @Test
    void issuesAndVerifiesV4PublicTokens() {
        UUID userId = UUID.randomUUID();

        String token = tokenService.issue(userId);

        assertTrue(token.startsWith("v4.public."));
        assertEquals(userId, tokenService.verify(token));
    }

    @Test
    void rejectsModifiedAndExpiredTokens() {
        String token = tokenService.issue(UUID.randomUUID());
        byte[] payload = Base64.getUrlDecoder()
                .decode(token.substring("v4.public.".length()));
        payload[payload.length - 1] ^= 1;
        String modified = "v4.public."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(payload);

        assertThrows(InvalidPasetoTokenException.class,
                () -> tokenService.verify(modified));

        PasetoTokenService expiredVerifier = new PasetoTokenService(
                keyPair.getPrivate(),
                keyPair.getPublic(),
                Clock.fixed(issuedAt.plusSeconds(901), ZoneOffset.UTC));
        assertThrows(InvalidPasetoTokenException.class,
                () -> expiredVerifier.verify(token));
    }

    @Test
    void rejectsWrongProtocolAndMalformedPayloads() {
        assertThrows(InvalidPasetoTokenException.class,
                () -> tokenService.verify("v3.public.not-a-token"));
        assertThrows(InvalidPasetoTokenException.class,
                () -> tokenService.verify("v4.public.!!!"));
    }

    @Test
    void usesTheRequiredLittleEndianPreAuthenticationEncoding() {
        byte[] encoded = PasetoTokenService.preAuthenticationEncoding(
                "a".getBytes(StandardCharsets.US_ASCII),
                "bc".getBytes(StandardCharsets.US_ASCII));

        assertEquals(
                "0200000000000000010000000000000061"
                        + "02000000000000006263",
                HexFormat.of().formatHex(encoded));
    }
}
