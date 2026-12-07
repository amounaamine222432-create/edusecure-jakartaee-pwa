package tn.supcom.edusecure.watermark;

public final class InvalidPdfException extends IllegalArgumentException {

    public InvalidPdfException(String message) {
        super(message);
    }

    public InvalidPdfException(String message, Throwable cause) {
        super(message, cause);
    }
}
