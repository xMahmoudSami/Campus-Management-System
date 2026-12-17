package com.university.client.network;

import com.university.shared.protocol.ActionType;
import com.university.shared.protocol.ProtocolCodec;
import com.university.shared.protocol.Request;
import com.university.shared.protocol.Response;
import com.university.shared.protocol.TlsConfig;

import javax.net.ssl.SSLSocket;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;

public class ServerConnection implements AutoCloseable {
    private final SSLSocket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private String token;
    private int userId;

    public ServerConnection() throws IOException {
        this(
                System.getenv().getOrDefault("UNIVERSITY_HOST", "localhost"),
                Integer.parseInt(System.getenv().getOrDefault("UNIVERSITY_PORT", "5050"))
        );
    }

    public ServerConnection(String host, int port) throws IOException {
        socket = TlsConfig.createClientSocket();
        socket.connect(new InetSocketAddress(host, port), 4000);
        socket.setSoTimeout(15000);
        socket.startHandshake();
        in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
    }

    // Send a framed request over TLS and capture session token/userId on LOGIN
    public synchronized Response send(ActionType action, Map<String, Object> payload) throws IOException {
        ProtocolCodec.write(out, new Request(action, userId, token, payload));
        Response r = ProtocolCodec.read(in, Response.class);
        if (!r.success()) {
            throw new IOException(r.message());
        }
        if (action == ActionType.LOGIN) {
            Map<String, Object> data = asMap(r.data());
            token = String.valueOf(data.get("token"));
            Map<String, Object> user = asMap(data.get("user"));
            userId = ((Number) user.get("user_id")).intValue();
        }
        return r;
    }

    private static Map<String, Object> asMap(Object value) throws IOException {
        if (!(value instanceof Map<?, ?> raw)) {
            throw new IOException("Unexpected server response payload.");
        }
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            out.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return out;
    }

    public int userId() {
        return userId;
    }

    // Close underlying TLS socket quietly
    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
