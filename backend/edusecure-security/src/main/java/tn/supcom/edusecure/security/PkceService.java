package tn.supcom.edusecure.security;

import jakarta.enterprise.context.ApplicationScoped;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;

@ApplicationScoped
public class PkceService {

    private static final Pattern VERIFIER_PATTERN =
            Pattern.compile("[A-Za-z0-9._~-]{43,128}");
    private static final SecureRandom RANDOM = new SecureRandom();

    public String generateVerifier() {
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    public String challenge(String verifier) {
        if (verifier == null || !VERIFIER_PATTERN.matcher(verifier).matches()) {
            throw new IllegalArgumentException("Invalid PKCE verifier");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public boolean verify(String verifier, String expectedChallenge) {
        if (expectedChallenge == null
                || !expectedChallenge.matches("[A-Za-z0-9_-]{43}")) {
            return false;
        }
        try {
            byte[] actual = challenge(verifier).getBytes(StandardCharsets.US_ASCII);
            byte[] expected = expectedChallenge.getBytes(StandardCharsets.US_ASCII);
            return MessageDigest.isEqual(actual, expected);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
