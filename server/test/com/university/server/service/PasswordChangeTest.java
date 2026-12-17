package com.university.server.service;

import com.university.server.dao.PasswordHasher;
import com.university.server.dao.UserDAO;
import com.university.server.network.ClientHandler;
import com.university.shared.protocol.ActionType;
import com.university.shared.protocol.ProtocolCodec;
import com.university.shared.protocol.Request;
import com.university.shared.protocol.Response;
import com.university.shared.protocol.TlsConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

class PasswordChangeTest {
    private static final class InMemoryUserDAO extends UserDAO {
        private final Map<String, Map<String, Object>> accounts = new ConcurrentHashMap<>();
        private final Map<String, String> hashes = new ConcurrentHashMap<>();

        void seed(int userId, String username, String role, String initialPassword) {
            accounts.put(username, Map.of(
                    "user_id", userId,
                    "username", username,
                    "full_name", "Synthetic " + role,
                    "email", username + "@university.edu",
                    "role", role
            ));
            hashes.put(username, PasswordHasher.hash(initialPassword));
        }

        @Override
        public Map<String, Object> authenticate(String username, String password) {
            String hash = hashes.get(username);
            if (hash == null || !PasswordHasher.verify(password, hash)) {
                return null;
            }
            return accounts.get(username);
        }

        @Override
        public void updatePassword(int userId, String username, String newPassword, Map<String, Object> actor)
                throws SQLException {
            updatePassword(userId, username, newPassword);
        }

        @Override
        public void updatePassword(int userId, String username, String newPassword) throws SQLException {
            if (userId < 1 || username == null || username.isBlank()) {
                throw new SQLException("Authenticated account identity is required");
            }
            if (newPassword == null || newPassword.length() < 8) {
                throw new SQLException("Choose a password of at least eight characters");
            }
            try {
                PasswordHasher.validateForHashing(newPassword);
            } catch (IllegalArgumentException e) {
                throw new SQLException(e.getMessage(), e);
            }
            Map<String, Object> acc = accounts.get(username);
            if (acc == null || ((Number) acc.get("user_id")).intValue() != userId) {
                throw new SQLException("Account not found");
            }
            hashes.put(username, PasswordHasher.hash(newPassword));
        }

        String hashOf(String username) {
            return hashes.get(username);
        }
    }

    @Test
    void authenticatedUsersAcrossAllRolesCanChangeOwnPasswordAndOldPasswordStopsWorking() throws SQLException {
        InMemoryUserDAO dao = new InMemoryUserDAO();
        dao.seed(11, "synth_student", "STUDENT", "OldStudent1!");
        dao.seed(12, "synth_instructor", "INSTRUCTOR", "OldInstructor1!");
        dao.seed(13, "synth_admin", "ADMIN", "OldAdmin1!");
        AuthService auth = new AuthService(dao);

        for (String[] entry : List.of(
                new String[]{"synth_student", "OldStudent1!", "NewStudent#2026"},
                new String[]{"synth_instructor", "OldInstructor1!", "NewInstructor#2026"},
                new String[]{"synth_admin", "OldAdmin1!", "NewAdmin#2026"}
        )) {
            String username = entry[0];
            String oldPw = entry[1];
            String newPw = entry[2];

            Map<String, Object> login = auth.login(username, oldPw);
            Map<String, Object> sessionUser = asMap(login.get("user"));
            String token = String.valueOf(login.get("token"));

            auth.changePassword(sessionUser, username, newPw);

            String updatedHash = dao.hashOf(username);
            assertTrue(PasswordHasher.verify(newPw, updatedHash));
            assertFalse(PasswordHasher.verify(oldPw, updatedHash));

            SQLException oldLoginErr = assertThrows(SQLException.class, () -> auth.login(username, oldPw));
            assertTrue(oldLoginErr.getMessage().contains("Invalid"));
            Map<String, Object> reLogin = auth.login(username, newPw);
            assertNotNull(reLogin.get("token"));
            auth.logout(token);
            auth.logout(String.valueOf(reLogin.get("token")));
        }
    }

    @Test
    void rejectsMismatchedUsernameAndInvalidPasswords() throws SQLException {
        InMemoryUserDAO dao = new InMemoryUserDAO();
        dao.seed(21, "synth_user", "STUDENT", "InitialPass1!");
        AuthService auth = new AuthService(dao);

        Map<String, Object> login = auth.login("synth_user", "InitialPass1!");
        Map<String, Object> sessionUser = asMap(login.get("user"));

        SQLException mismatch = assertThrows(SQLException.class,
                () -> auth.changePassword(sessionUser, "another_user", "ValidNewPass1!"));
        assertTrue(mismatch.getMessage().contains("does not match"));

        SQLException tooShort = assertThrows(SQLException.class,
                () -> auth.changePassword(sessionUser, "synth_user", "short7"));
        assertTrue(tooShort.getMessage().contains("eight characters"));

        SQLException tooLong = assertThrows(SQLException.class,
                () -> auth.changePassword(sessionUser, "synth_user", "x".repeat(73)));
        assertTrue(tooLong.getMessage().contains("72 UTF-8 bytes"));

        assertTrue(PasswordHasher.verify("InitialPass1!", dao.hashOf("synth_user")));
    }

    @Test
    void enforcesAuthenticationAndSessionIdentityOverTlsClientHandler(@TempDir Path tempDir) throws Exception {
        InMemoryUserDAO dao = new InMemoryUserDAO();
        dao.seed(31, "alice", "STUDENT", "AlicePass1!");
        dao.seed(32, "bob", "STUDENT", "BobPass1!");
        AuthService auth = new AuthService(dao);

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

            Thread acceptLoop = new Thread(() -> {
                while (!server.isClosed()) {
                    try {
                        pool.execute(new ClientHandler(server.accept(), auth));
                    } catch (IOException ignored) {
                        break;
                    }
                }
            });
            acceptLoop.setDaemon(true);
            acceptLoop.start();

            try (SSLSocket socket = connect(clientCtx, "127.0.0.1", port)) {
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
                DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));

                // Unauthenticated CHANGE_PASSWORD is rejected.
                ProtocolCodec.write(out, new Request(ActionType.CHANGE_PASSWORD, 31, null,
                        Map.of("username", "alice", "newPassword", "NewAlice1!")));
                Response unauth = ProtocolCodec.read(in, Response.class);
                assertFalse(unauth.success());
                assertTrue(unauth.message().contains("Session expired"));

                // Sign in as alice.
                ProtocolCodec.write(out, new Request(ActionType.LOGIN, 0, null,
                        Map.of("username", "alice", "password", "AlicePass1!")));
                Response loginResp = ProtocolCodec.read(in, Response.class);
                assertTrue(loginResp.success());
                Map<String, Object> loginData = asMap(loginResp.data());
                String aliceToken = String.valueOf(loginData.get("token"));

                // Attempt to change bob's password by forging userId or username is rejected.
                ProtocolCodec.write(out, new Request(ActionType.CHANGE_PASSWORD, 32, aliceToken,
                        Map.of("username", "bob", "newPassword", "HackedBob1!")));
                Response forgedIdResp = ProtocolCodec.read(in, Response.class);
                assertFalse(forgedIdResp.success());
                assertTrue(forgedIdResp.message().contains("mismatch"));

                ProtocolCodec.write(out, new Request(ActionType.CHANGE_PASSWORD, 31, aliceToken,
                        Map.of("username", "bob", "newPassword", "HackedBob1!")));
                Response forgedUserResp = ProtocolCodec.read(in, Response.class);
                assertFalse(forgedUserResp.success());
                assertTrue(forgedUserResp.message().contains("does not match"));
                assertTrue(PasswordHasher.verify("BobPass1!", dao.hashOf("bob")));

                // Valid self-service change for alice succeeds.
                ProtocolCodec.write(out, new Request(ActionType.CHANGE_PASSWORD, 31, aliceToken,
                        Map.of("username", "alice", "newPassword", "AliceNewPass#2")));
                Response okResp = ProtocolCodec.read(in, Response.class);
                assertTrue(okResp.success());
                assertTrue(PasswordHasher.verify("AliceNewPass#2", dao.hashOf("alice")));
                assertFalse(PasswordHasher.verify("AlicePass1!", dao.hashOf("alice")));
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map<?, ?> raw)) {
            return Map.of();
        }
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            out.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return out;
    }

    private static SSLSocket connect(SSLContext ctx, String host, int port) throws IOException {
        SSLSocket socket = (SSLSocket) ctx.getSocketFactory().createSocket();
        SSLParameters params = socket.getSSLParameters();
        params.setEndpointIdentificationAlgorithm("HTTPS");
        params.setProtocols(TlsConfig.enabledProtocols(ctx));
        socket.setSSLParameters(params);
        socket.connect(new InetSocketAddress(host, port), 3000);
        socket.setSoTimeout(5000);
        socket.startHandshake();
        return socket;
    }

    private static void generateCert(Path keystore, Path cert, Path truststore, String password) throws Exception {
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        runKeytool(List.of(
                keytool, "-genkeypair", "-alias", "campus-server",
                "-keyalg", "RSA", "-keysize", "2048", "-validity", "30",
                "-storetype", "PKCS12", "-keystore", keystore.toString(),
                "-storepass", password, "-keypass", password,
                "-dname", "CN=localhost, O=University, C=US",
                "-ext", "SAN=dns:localhost,ip:127.0.0.1"
        ));
        runKeytool(List.of(
                keytool, "-exportcert", "-alias", "campus-server",
                "-keystore", keystore.toString(), "-storepass", password,
                "-rfc", "-file", cert.toString()
        ));
        runKeytool(List.of(
                keytool, "-importcert", "-noprompt", "-alias", "campus-server",
                "-file", cert.toString(), "-storetype", "PKCS12",
                "-keystore", truststore.toString(), "-storepass", password
        ));
    }

    private static void runKeytool(List<String> command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        if (process.waitFor() != 0) {
            throw new IllegalStateException("keytool failed: " + output);
        }
    }
}
