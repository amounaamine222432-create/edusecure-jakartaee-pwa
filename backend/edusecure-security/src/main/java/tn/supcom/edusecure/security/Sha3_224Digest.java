package tn.supcom.edusecure.security;

import jakarta.enterprise.context.ApplicationScoped;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

@ApplicationScoped
public class Sha3_224Digest {

    public byte[] digest(byte[] input) {
        if (input == null) {
            throw new IllegalArgumentException("Input is required");
        }
        try {
            return MessageDigest.getInstance("SHA3-224").digest(input);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA3-224 is unavailable", exception);
        }
    }
}
