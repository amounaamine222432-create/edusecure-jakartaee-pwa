package tn.supcom.edusecure.security;

import jakarta.enterprise.context.ApplicationScoped;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

@ApplicationScoped
public class Argon2idPasswordHasher {

    private static final int MEMORY_KIB = 65_536;
    private static final int ITERATIONS = 3;
    private static final int PARALLELISM = 1;
    private static final int SALT_LENGTH = 16;
    private static final int HASH_LENGTH = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    public String hash(char[] password) {
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("Password is required");
        }
        byte[] salt = new byte[SALT_LENGTH];
        RANDOM.nextBytes(salt);
        byte[] derived = derive(password, salt);
        try {
            Base64.Encoder encoder = Base64.getEncoder().withoutPadding();
            return "$argon2id$v=19$m=" + MEMORY_KIB
                    + ",t=" + ITERATIONS
                    + ",p=" + PARALLELISM
                    + "$" + encoder.encodeToString(salt)
                    + "$" + encoder.encodeToString(derived);
        } finally {
            java.util.Arrays.fill(derived, (byte) 0);
            java.util.Arrays.fill(salt, (byte) 0);
        }
    }

    public boolean verify(char[] password, String encodedHash) {
        if (password == null || encodedHash == null) {
            return false;
        }
        String[] parts = encodedHash.split("\\$", -1);
        String parameters = "m=" + MEMORY_KIB
                + ",t=" + ITERATIONS + ",p=" + PARALLELISM;
        if (parts.length != 6
                || !parts[1].equals("argon2id")
                || !parts[2].equals("v=19")
                || !parts[3].equals(parameters)) {
            return false;
        }
        try {
            byte[] salt = Base64.getDecoder().decode(parts[4]);
            byte[] expected = Base64.getDecoder().decode(parts[5]);
            if (salt.length != SALT_LENGTH || expected.length != HASH_LENGTH) {
                return false;
            }
            byte[] actual = derive(password, salt);
            try {
                return MessageDigest.isEqual(expected, actual);
            } finally {
                java.util.Arrays.fill(actual, (byte) 0);
                java.util.Arrays.fill(expected, (byte) 0);
                java.util.Arrays.fill(salt, (byte) 0);
            }
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static byte[] derive(char[] password, byte[] salt) {
        Argon2Parameters parameters = new Argon2Parameters.Builder(
                Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(MEMORY_KIB)
                .withIterations(ITERATIONS)
                .withParallelism(PARALLELISM)
                .withSalt(salt)
                .build();
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(parameters);
        byte[] result = new byte[HASH_LENGTH];
        generator.generateBytes(password, result);
        return result;
    }
}
