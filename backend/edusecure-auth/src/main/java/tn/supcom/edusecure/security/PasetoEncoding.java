package tn.supcom.edusecure.security;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class PasetoEncoding {

    private PasetoEncoding() {
    }

    public static byte[] preAuthenticationEncoding(byte[]... pieces) {
        long length = 8;
        for (byte[] piece : pieces) {
            length += 8L + piece.length;
        }
        if (length > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("PASETO message is too large");
        }
        ByteBuffer encoded = ByteBuffer.allocate((int) length)
                .order(ByteOrder.LITTLE_ENDIAN);
        encoded.putLong(pieces.length);
        for (byte[] piece : pieces) {
            encoded.putLong(piece.length);
            encoded.put(piece);
        }
        return encoded.array();
    }
}
