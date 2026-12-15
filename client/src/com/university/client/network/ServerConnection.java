package com.university.client.network;

import com.university.shared.protocol.ProtocolIO;
import com.university.shared.protocol.Request;
import com.university.shared.protocol.Response;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.locks.ReentrantLock;

/** Persistent TCP connection for one logged-in client session. */
public class ServerConnection implements AutoCloseable {
    private final String host;
    private final int port;
    private final int connectTimeoutMillis;
    private final ReentrantLock requestLock = new ReentrantLock();
    private Socket socket;
    private DataInputStream input;
    private DataOutputStream output;

    public ServerConnection() {
        this("localhost", 5000, 5000);
    }

    public ServerConnection(String host, int port, int connectTimeoutMillis) {
        this.host = host;
        this.port = port;
        this.connectTimeoutMillis = connectTimeoutMillis;
    }

    public synchronized void connect() throws IOException {
        if (isConnected())
            return;
        Socket newSocket = new Socket();
        newSocket.connect(new InetSocketAddress(host, port), connectTimeoutMillis);
        newSocket.setKeepAlive(true);
        socket = newSocket;
        input = new DataInputStream(socket.getInputStream());
        output = new DataOutputStream(socket.getOutputStream());
    }

    /**
     * Call this method from a JavaFX Task/background thread, never directly on the
     * FX thread.
     */
    public Response sendRequest(Request request) throws IOException {
        requestLock.lock();
        try {
            if (!isConnected())
                throw new IOException("Not connected to the university server");
            ProtocolIO.write(output, request.encode());
            return Response.decode(ProtocolIO.read(input));
        } finally {
            requestLock.unlock();
        }
    }

    public synchronized boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed() && !socket.isInputShutdown()
                && !socket.isOutputShutdown();
    }

    @Override
    public synchronized void close() {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException e) {
                System.err.println("Error closing server connection: " + e.getMessage());
            } finally {
                socket = null;
                input = null;
                output = null;
            }
        }
    }
}
