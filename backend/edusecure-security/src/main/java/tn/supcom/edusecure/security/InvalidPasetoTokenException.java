package tn.supcom.edusecure.security;

public final class InvalidPasetoTokenException extends RuntimeException {

    public InvalidPasetoTokenException() {
        super("Invalid access token");
    }
}
