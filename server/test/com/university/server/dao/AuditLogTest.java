package com.university.server.dao;

import com.university.server.network.ClientHandler;
import com.university.server.service.AdminService;
import com.university.server.service.AuthService;
import com.university.shared.protocol.ActionType;
import com.university.shared.protocol.ProtocolCodec;
import com.university.shared.protocol.Request;
import com.university.shared.protocol.Response;
import com.university.shared.protocol.TlsConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditLogTest {

    @Test
    void auditMetadataStripsAllSensitiveFields() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("username", "student_x");
        raw.put("password", "PlainSecret1!");
        raw.put("newPassword", "PlainSecret2!");
        raw.put("password_hash", "$2a$12$abcdef");
        raw.put("token", "jwt-or-uuid-token");
        raw.put("keystore", "server.p12");
        raw.put("truststore", "trust.p12");
        raw.put("secret", "top-secret");
        raw.put("department", "CS");

        String json = AuditDAO.toSafeJson(raw);
        assertNotNull(json);
        assertTrue(json.contains("\"username\":\"student_x\""));
        assertTrue(json.contains("\"department\":\"CS\""));
        assertFalse(json.contains("PlainSecret"));
        assertFalse(json.contains("$2a$12$"));
        assertFalse(json.contains("jwt-or-uuid-token"));
        assertFalse(json.contains("server.p12"));
        assertFalse(json.contains("trust.p12"));
        assertFalse(json.contains("top-secret"));
    }

    @Test
    void auditDaoIsStrictlyAppendOnly() {
        List<String> methodNames = Arrays.stream(AuditDAO.class.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()))
                .map(Method::getName)
                .toList();
        assertTrue(methodNames.stream().noneMatch(n ->
                n.toLowerCase().contains("delete")
                        || n.toLowerCase().contains("update")
                        || n.toLowerCase().contains("modify")
                        || n.toLowerCase().contains("truncate")));
    }

    @Test
    void tlsServerEnforcesAdminOnlyAuditAccessAndServerDerivedActor(@TempDir Path tempDir) throws Exception {
        List<Map<String, Object>> recorded = new CopyOnWriteArrayList<>();
        AtomicReference<Map<String, Object>> lastActor = new AtomicReference<>();

        AuthService auth = new AuthService(new UserDAO() {
            @Override
            public Map<String, Object> authenticate(String username, String password) throws SQLException {
                return switch (username) {
                    case "admin1" -> Map.of("user_id", 1, "username", "admin1", "full_name", "Mahmoud", "role", "ADMIN");
                    case "admin2" -> Map.of("user_id", 2, "username", "admin2", "full_name", "Nadia", "role", "ADMIN");
                    case "student1" -> Map.of("user_id", 10, "username", "student1", "full_name", "Sara", "role", "STUDENT");
                    case "instructor1" -> Map.of("user_id", 20, "username", "instructor1", "full_name", "Omar", "role", "INSTRUCTOR");
                    default -> throw new SQLException("Invalid credentials");
                };
            }
        });

        AdminService stubAdmin = new AdminService() {
            @Override
            public void user(Map<String, Object> actor, String op, Map<String, Object> data) throws SQLException {
                lastActor.set(actor);
                if ("FAIL".equals(op)) {
                    throw new SQLException("Simulated failure");
                }
                recorded.add(0, Map.of(
                        "audit_id", recorded.size() + 1L,
                        "admin_username", actor.get("username"),
                        "admin_name", actor.get("full_name"),
                        "action_type", "ADD".equals(op) ? "CREATE" : "EDIT".equals(op) ? "UPDATE" : "DELETE",
                        "entity_type", "USER",
                        "target_label", String.valueOf(data.getOrDefault("username", "user")),
                        "description", "Admin " + actor.get("full_name") + " performed " + op,
                        "created_at", "2026-12-17 09:00:00"
                ));
            }

            @Override
            public void course(Map<String, Object> actor, String op, Map<String, Object> data) {
                lastActor.set(actor);
                recorded.add(0, Map.of(
                        "audit_id", recorded.size() + 1L,
                        "admin_username", actor.get("username"),
                        "admin_name", actor.get("full_name"),
                        "action_type", "ADD".equals(op) ? "CREATE" : "UPDATE".equals(op) ? "UPDATE" : "DELETE",
                        "entity_type", "COURSE",
                        "target_label", String.valueOf(data.getOrDefault("courseName", "Course")),
                        "description", "Admin " + actor.get("full_name") + " " + op + " course",
                        "created_at", "2026-12-17 09:01:00"
                ));
            }

            @Override
            public Map<String, Object> auditLogs(Map<String, Object> filters) {
                return Map.of(
                        "items", List.copyOf(recorded),
                        "total", recorded.size(),
                        "limit", 25,
                        "offset", 0,
                        "hasMore", false,
                        "admins", List.of()
                );
            }
        };

        Path keystore = tempDir.resolve("server.p12");
        Path cert = tempDir.resolve("server.cer");
        Path truststore = tempDir.resolve("trust.p12");
        generateCert(keystore, cert, truststore, "test-pass");

        SSLContext serverCtx = TlsConfig.buildServerContext(keystore, "test-pass".toCharArray(), "test-pass".toCharArray());
        SSLContext clientCtx = TlsConfig.buildClientContext(truststore, "test-pass".toCharArray());
        ExecutorService pool = Executors.newFixedThreadPool(2);

        try (SSLServerSocket server = (SSLServerSocket) serverCtx.getServerSocketFactory().createServerSocket(0)) {
            server.setEnabledProtocols(TlsConfig.enabledProtocols(serverCtx));
            int port = server.getLocalPort();
            Thread accept = new Thread(() -> {
                while (!server.isClosed()) {
                    try {
                        pool.execute(new ClientHandler(server.accept(), auth, stubAdmin));
                    } catch (IOException ignored) {
                        break;
                    }
                }
            });
            accept.setDaemon(true);
            accept.start();

            // 1. Student and Instructor are rejected from GET_AUDIT_LOGS
            for (String nonAdmin : List.of("student1", "instructor1")) {
                try (SSLSocket s = connect(clientCtx, "127.0.0.1", port)) {
                    DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                    DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                    String token = login(out, in, nonAdmin);
                    ProtocolCodec.write(out, new Request(ActionType.GET_AUDIT_LOGS, 0, token, Map.of()));
                    Response r = ProtocolCodec.read(in, Response.class);
                    assertFalse(r.success());
                    assertTrue(r.message().contains("not permitted"));
                }
            }

            // 2. Admin1 creates a user while attempting to spoof actor in payload -> server uses admin1 from session
            try (SSLSocket s = connect(clientCtx, "127.0.0.1", port)) {
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                String token1 = login(out, in, "admin1");
                ProtocolCodec.write(out, new Request(ActionType.MANAGE_USER, 1, token1,
                        Map.of("operation", "ADD", "username", "new_stud", "adminUsername", "admin2")));
                Response addResp = ProtocolCodec.read(in, Response.class);
                assertTrue(addResp.success());
                assertEquals("admin1", lastActor.get().get("username"));

                // Forged userId=2 with admin1's token is rejected
                ProtocolCodec.write(out, new Request(ActionType.GET_AUDIT_LOGS, 2, token1, Map.of()));
                Response forged = ProtocolCodec.read(in, Response.class);
                assertFalse(forged.success());
                assertTrue(forged.message().contains("mismatch"));
            }

            // 3. Admin2 deletes a course, then Admin1 queries audit log and sees both Admin1 and Admin2 events (newest first)
            try (SSLSocket s = connect(clientCtx, "127.0.0.1", port)) {
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                String token2 = login(out, in, "admin2");
                ProtocolCodec.write(out, new Request(ActionType.DELETE_COURSE, 2, token2,
                        Map.of("courseId", 5, "courseName", "Linear Algebra")));
                assertTrue(ProtocolCodec.read(in, Response.class).success());
            }

            try (SSLSocket s = connect(clientCtx, "127.0.0.1", port)) {
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                String token1 = login(out, in, "admin1");
                ProtocolCodec.write(out, new Request(ActionType.GET_AUDIT_LOGS, 1, token1, Map.of("limit", 25, "offset", 0)));
                Response r = ProtocolCodec.read(in, Response.class);
                assertTrue(r.success());
                List<Map<String, Object>> items = asMapList(asMap(r.data()).get("items"));
                assertEquals(2, items.size());
                assertEquals("admin2", items.get(0).get("admin_username"));
                assertEquals("admin1", items.get(1).get("admin_username"));
            }
            assertNull(AuditDAO.toSafeJson(Map.of("password", "secret")));
        } finally {
            pool.shutdownNow();
        }
    }

    private static String login(DataOutputStream out, DataInputStream in, String username) throws IOException {
        ProtocolCodec.write(out, new Request(ActionType.LOGIN, 0, null, Map.of("username", username, "password", "pw")));
        Response resp = ProtocolCodec.read(in, Response.class);
        assertTrue(resp.success());
        return String.valueOf(asMap(resp.data()).get("token"));
    }

    private static SSLSocket connect(SSLContext ctx, String host, int port) throws IOException {
        SSLSocket socket = (SSLSocket) ctx.getSocketFactory().createSocket(host, port);
        socket.setEnabledProtocols(TlsConfig.enabledProtocols(ctx));
        socket.setSoTimeout(5000);
        socket.startHandshake();
        return socket;
    }

    private static void generateCert(Path keystore, Path cert, Path truststore, String pass) throws Exception {
        runKeytool(
                "-genkeypair", "-alias", "campus", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "10", "-keystore", keystore.toString(), "-storetype", "PKCS12",
                "-storepass", pass, "-keypass", pass,
                "-dname", "CN=localhost, OU=Test, O=Campus, L=Local, C=US",
                "-ext", "SAN=dns:localhost,ip:127.0.0.1"
        );
        runKeytool(
                "-exportcert", "-alias", "campus", "-keystore", keystore.toString(),
                "-storepass", pass, "-file", cert.toString()
        );
        runKeytool(
                "-importcert", "-noprompt", "-alias", "campus", "-keystore", truststore.toString(),
                "-storetype", "PKCS12", "-storepass", pass, "-file", cert.toString()
        );
    }

    private static void runKeytool(String... args) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add(Path.of(System.getProperty("java.home"), "bin", "keytool").toString());
        cmd.addAll(Arrays.asList(args));
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes());
        if (p.waitFor() != 0) {
            throw new IllegalStateException("keytool failed: " + output);
        }
    }

    private static Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map<?, ?> raw)) {
            return Map.of();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : raw.entrySet()) {
            out.put(String.valueOf(e.getKey()), e.getValue());
        }
        return out;
    }

    private static List<Map<String, Object>> asMapList(Object value) {
        if (!(value instanceof List<?> raw)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            if (item instanceof Map<?, ?>) {
                out.add(asMap(item));
            }
        }
        return out;
    }
}
