package com.university.server;

import com.university.server.network.ClientHandler;
import com.university.server.service.*;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Server entry point. Supply repository adapters from the JDBC/DAO module. */
public class ServerMain {
    private static final int PORT = 5000;
    private static final int THREAD_POOL_SIZE = 20;

    private final AuthService authService;
    private final CourseService courseService;
    private final EnrollmentService enrollmentService;
    private final AdminService adminService;
    private final ExecutorService clientPool = Executors.newFixedThreadPool(THREAD_POOL_SIZE);

    public ServerMain(AuthService authService, CourseService courseService,
                      EnrollmentService enrollmentService, AdminService adminService) {
        this.authService = authService;
        this.courseService = courseService;
        this.enrollmentService = enrollmentService;
        this.adminService = adminService;
    }

    public void start() throws IOException {
        Runtime.getRuntime().addShutdownHook(new Thread(this::stop, "server-shutdown"));
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            System.out.println("University server listening on port " + PORT);
            while (!clientPool.isShutdown()) {
                try {
                    Socket client = serverSocket.accept();
                    clientPool.execute(new ClientHandler(client, authService, courseService,
                            enrollmentService, adminService));
                } catch (IOException e) {
                    if (!serverSocket.isClosed()) throw e;
                }
            }
        } finally {
            stop();
        }
    }

    public void stop() {
        clientPool.shutdown();
        try {
            if (!clientPool.awaitTermination(5, TimeUnit.SECONDS)) clientPool.shutdownNow();
        } catch (InterruptedException e) {
            clientPool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /** The database teammate must provide implementations of these repository contracts. */
    public static void main(String[] args) {
        System.err.println("Configure JDBC repository adapters in ServerMain.main before starting the server.");
        System.err.println("See INTEGRATION_NOTES.md for the required adapter contracts.");
    }
}
