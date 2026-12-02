package tn.supcom.edusecure.security;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class PkceServiceTest {

    private final PkceService pkce = new PkceService();
    private final Sha3_224Digest sha3 = new Sha3_224Digest();

    @Test
    void implementsTheRfc7636S256Challenge() {
        String verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
        String challenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

        assertEquals(challenge, pkce.challenge(verifier));
        assertTrue(pkce.verify(verifier, challenge));
        assertFalse(pkce.verify(verifier, challenge + "x"));
    }

    @Test
    void generatesValidVerifierAndRejectsShortVerifier() {
        String verifier = pkce.generateVerifier();

        assertEquals(43, verifier.length());
        assertDoesNotThrow(() -> pkce.challenge(verifier));
        assertThrows(IllegalArgumentException.class,
                () -> pkce.challenge("too-short"));
    }

    @Test
    void computesSha3_224IndependentlyFromPkce() {
        byte[] emptyDigest = sha3.digest(new byte[0]);

        assertEquals(
                "6b4e03423667dbb73b6e15454f0eb1abd4597f9a1b078e3f5b5a6bc7",
                HexFormat.of().formatHex(emptyDigest));
        assertEquals(28, sha3.digest(
                "separate digest".getBytes(StandardCharsets.UTF_8)).length);
    }
}
