package com.university.shared.protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Length-prefixed UTF-8 framing shared by the JavaFX client and TCP server. */
public final class ProtocolIO {
    private static final int MAX_FRAME_BYTES = 16 * 1024 * 1024;

    private ProtocolIO() {}

    // Write 4-byte length prefix followed by UTF-8 message bytes
    public static void write(DataOutputStream out, String message) throws IOException {
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(message, "message");

        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_FRAME_BYTES) {
            throw new IOException("Protocol frame exceeds the maximum size of " + MAX_FRAME_BYTES + " bytes");
        }

        out.writeInt(bytes.length);
        out.write(bytes);
        out.flush();
    }

    // Read 4-byte length prefix and exact UTF-8 payload bytes
    public static String read(DataInputStream in) throws IOException {
        Objects.requireNonNull(in, "in");

        int length = in.readInt();
        if (length < 0 || length > MAX_FRAME_BYTES) {
            throw new IOException("Invalid protocol frame length: " + length);
        }

        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
