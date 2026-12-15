package com.university.shared.protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Length-prefixed UTF-8 framing over DataInputStream/DataOutputStream. */
public final class ProtocolIO {
    private static final int MAX_MESSAGE_BYTES = 1_000_000;
    private ProtocolIO() {}

    public static void write(DataOutputStream out, String message) throws IOException {
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_MESSAGE_BYTES) throw new IOException("Message exceeds protocol limit");
        out.writeInt(bytes.length);
        out.write(bytes);
        out.flush();
    }

    public static String read(DataInputStream in) throws IOException {
        final int length;
        try {
            length = in.readInt();
        } catch (EOFException e) {
            throw e;
        }
        if (length < 0 || length > MAX_MESSAGE_BYTES) throw new IOException("Invalid message length: " + length);
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
