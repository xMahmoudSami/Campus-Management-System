package com.university.server;

import com.university.server.dao.DatabaseConnection;
import com.university.server.network.ClientHandler;
import com.university.server.service.AuthService;
import com.university.shared.protocol.TlsConfig;

import javax.net.ssl.SSLServerSocket;
import java.io.IOException;
import java.net.Socket;
import java.sql.Connection;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

// Entry point for the multi-threaded TLS TCP server
public class ServerMain {
    public static void main(String[] args) throws Exception {
        // Load port and idle timeout settings
        int port = Integer.parseInt(System.getenv().getOrDefault("UNIVERSITY_PORT", "5050"));
        int idleTimeoutMs = Integer.parseInt(System.getenv().getOrDefault("UNIVERSITY_CLIENT_IDLE_TIMEOUT_MS", "1800000"));
        if (idleTimeoutMs < 1) throw new IllegalArgumentException("UNIVERSITY_CLIENT_IDLE_TIMEOUT_MS must be positive");
        // Verify MySQL connectivity before accepting client connections
        try (Connection connection = DatabaseConnection.open()) {
            System.out.println("Database connection ready (" + connection.getCatalog() + ").");
        }

        // Start worker pool and TLS accept loop
        ExecutorService pool = createWorkerPool();
        AuthService auth = new AuthService();
        try (SSLServerSocket server = TlsConfig.createServerSocket(port)) {
            System.out.println("University TLS server listening on port " + port);
            while (!server.isClosed()) {
                Socket client = server.accept();
                try {
                    client.setSoTimeout(idleTimeoutMs);
                    pool.execute(new ClientHandler(client, auth));
                } catch (RuntimeException | IOException e) {
                    closeQuietly(client);
                    if (e instanceof java.util.concurrent.RejectedExecutionException) {
                        System.err.println("Client rejected: server worker capacity reached.");
                    } else {
                        System.err.println("Unable to initialize client connection: " + e.getMessage());
                    }
                }
            }
        } finally {
            pool.shutdown();
        }
    }

    // Bounded worker pool to handle concurrent client sockets safely
    private static ExecutorService createWorkerPool() {
        return new ThreadPoolExecutor(4, 32, 60, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(256), new ThreadPoolExecutor.AbortPolicy());
    }

    // Close socket ignoring cleanup errors
    private static void closeQuietly(Socket socket) {
        try { socket.close(); } catch (IOException ignored) { }
    }
}
