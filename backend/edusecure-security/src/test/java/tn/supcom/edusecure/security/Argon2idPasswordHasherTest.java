package tn.supcom.edusecure.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class Argon2idPasswordHasherTest {

    private final Argon2idPasswordHasher hasher =
            new Argon2idPasswordHasher();

    @Test
    void hashesAndVerifiesPasswordsWithArgon2id() {
        char[] password = "correct horse battery staple".toCharArray();

        String encoded = hasher.hash(password);

        assertTrue(encoded.startsWith(
                "$argon2id$v=19$m=65536,t=3,p=1$"));
        assertTrue(hasher.verify(
                "correct horse battery staple".toCharArray(), encoded));
        assertFalse(hasher.verify(
                "incorrect password".toCharArray(), encoded));
    }

    @Test
    void rejectsMalformedHashesAndEmptyPasswords() {
        assertFalse(hasher.verify("password".toCharArray(), "not-a-hash"));
        assertThrows(IllegalArgumentException.class,
                () -> hasher.hash(new char[0]));
    }
}
