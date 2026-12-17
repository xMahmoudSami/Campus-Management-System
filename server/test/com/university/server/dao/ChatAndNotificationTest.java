package com.university.server.dao;

import com.university.server.network.ClientHandler;
import com.university.server.service.AdminService;
import com.university.server.service.AuthService;
import com.university.server.service.ChatService;
import com.university.server.service.NotificationService;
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
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatAndNotificationTest {

    @Test
    void validatesMessageContentAndParticipantRoles() throws SQLException {
        SQLException empty = assertThrows(SQLException.class, () -> ChatDAO.validateMessageContent("   "));
        assertNotNull(empty.getMessage());

        SQLException tooLong = assertThrows(SQLException.class,
                () -> ChatDAO.validateMessageContent("a".repeat(ChatDAO.MAX_MESSAGE_LENGTH + 1)));
        assertNotNull(tooLong.getMessage());

        assertEquals("Hello Dr. Omar", ChatDAO.validateMessageContent("  Hello Dr. Omar  "));

        SQLException adminDenied = assertThrows(SQLException.class, () -> ChatDAO.normalizeParticipantRole("ADMIN"));
        assertNotNull(adminDenied.getMessage());
    }

    @Test
    void enforcesChatAuthorizationAndNotificationOwnershipOverTls(@TempDir Path tempDir) throws Exception {
        // Synthetic academic relationship: student1 (uid 10) <-> instructor1 (uid 20) ONLY.
        // instructor2 (uid 21) and student2 (uid 11) are unrelated. admin1 (uid 1) is ADMIN.
        List<Map<String, Object>> storedMessages = new CopyOnWriteArrayList<>();
        List<Map<String, Object>> storedNotifs = new CopyOnWriteArrayList<>();
        AtomicLong msgSeq = new AtomicLong(1);
        AtomicLong notifSeq = new AtomicLong(1);

        AuthService auth = new AuthService(new UserDAO() {
            @Override
            public Map<String, Object> authenticate(String username, String password) throws SQLException {
                return switch (username) {
                    case "admin1" -> Map.of("user_id", 1, "username", "admin1", "full_name", "Nadia", "role", "ADMIN");
                    case "student1" -> Map.of("user_id", 10, "username", "student1", "full_name", "Sara", "role", "STUDENT");
                    case "student2" -> Map.of("user_id", 11, "username", "student2", "full_name", "Ali", "role", "STUDENT");
                    case "instructor1" -> Map.of("user_id", 20, "username", "instructor1", "full_name", "Dr. Omar", "role", "INSTRUCTOR");
                    case "instructor2" -> Map.of("user_id", 21, "username", "instructor2", "full_name", "Dr. Mona", "role", "INSTRUCTOR");
                    default -> throw new SQLException("Invalid credentials");
                };
            }
        });

        ChatService chatService = new ChatService(new ChatDAO() {
            @Override
            public Map<String, Object> listConversations(int userId, String role) throws SQLException {
                ChatDAO.normalizeParticipantRole(role);
                if (userId == 10 || userId == 20) {
                    int unread = (int) storedMessages.stream()
                            .filter(m -> ((Number) m.get("sender_user_id")).intValue() != userId && !Boolean.TRUE.equals(m.get("is_read")))
                            .count();
                    return Map.of(
                            "conversations", List.of(Map.of(
                                    "conversation_id", 100L,
                                    "peer_user_id", userId == 10 ? 20 : 10,
                                    "peer_name", userId == 10 ? "Dr. Omar" : "Sara",
                                    "peer_role", userId == 10 ? "INSTRUCTOR" : "STUDENT",
                                    "shared_courses", "Database Systems",
                                    "unread_count", unread
                            )),
                            "totalUnread", unread
                    );
                }
                return Map.of("conversations", List.of(), "totalUnread", 0);
            }

            @Override
            public Map<String, Object> getMessages(int userId, String role, long convId, int peerId, int limit, int offset)
                    throws SQLException {
                ChatDAO.normalizeParticipantRole(role);
                if (userId != 10 && userId != 20) {
                    throw new SQLException("You are not a participant in this conversation");
                }
                for (int i = 0; i < storedMessages.size(); i++) {
                    Map<String, Object> m = storedMessages.get(i);
                    if (((Number) m.get("sender_user_id")).intValue() != userId) {
                        Map<String, Object> updated = new LinkedHashMap<>(m);
                        updated.put("is_read", true);
                        storedMessages.set(i, updated);
                    }
                }
                return Map.of("conversationId", 100L, "items", List.copyOf(storedMessages), "total", storedMessages.size(), "hasMore", false);
            }

            @Override
            public Map<String, Object> sendMessage(int senderUid, String senderRole, String senderName, long convId, int peerId, String raw)
                    throws SQLException {
                ChatDAO.normalizeParticipantRole(senderRole);
                String content = ChatDAO.validateMessageContent(raw);
                boolean authorizedPair = (senderUid == 10 && (peerId == 20 || convId == 100L))
                        || (senderUid == 20 && (peerId == 10 || convId == 100L));
                if (!authorizedPair) {
                    throw new SQLException("You can only message instructors or students from your active courses");
                }
                Map<String, Object> msg = new LinkedHashMap<>();
                msg.put("message_id", msgSeq.getAndIncrement());
                msg.put("conversation_id", 100L);
                msg.put("sender_user_id", senderUid);
                msg.put("sender_name", senderName);
                msg.put("content", content);
                msg.put("sent_at", "2026-12-17 09:05:00");
                msg.put("is_read", false);
                storedMessages.add(msg);

                int recipientUid = senderUid == 10 ? 20 : 10;
                Map<String, Object> notif = new LinkedHashMap<>();
                notif.put("notification_id", notifSeq.getAndIncrement());
                notif.put("recipient_user_id", recipientUid);
                notif.put("notification_type", "CHAT_MESSAGE");
                notif.put("title", "New message from " + senderName);
                notif.put("description", content);
                notif.put("is_read", false);
                notif.put("created_at", "2026-12-17 09:05:00");
                storedNotifs.add(notif);
                return msg;
            }
        });

        // Pre-seed one GRADE_PUBLISHED notification for student1 only
        Map<String, Object> gradeNotif = new LinkedHashMap<>();
        gradeNotif.put("notification_id", notifSeq.getAndIncrement());
        gradeNotif.put("recipient_user_id", 10);
        gradeNotif.put("notification_type", "GRADE_PUBLISHED");
        gradeNotif.put("title", "Grade published: Database Systems");
        gradeNotif.put("description", "Your grade (A) for Database Systems has been published.");
        gradeNotif.put("is_read", false);
        gradeNotif.put("created_at", "2026-12-17 09:00:00");
        storedNotifs.add(gradeNotif);

        NotificationService notifService = new NotificationService(new NotificationDAO() {
            @Override
            public Map<String, Object> listForUser(int userId, int limit, int offset) {
                List<Map<String, Object>> mine = storedNotifs.stream()
                        .filter(n -> ((Number) n.get("recipient_user_id")).intValue() == userId)
                        .toList();
                int unread = (int) mine.stream().filter(n -> !Boolean.TRUE.equals(n.get("is_read"))).count();
                return Map.of("items", mine, "total", mine.size(), "unreadCount", unread, "hasMore", false);
            }

            @Override
            public int unreadCount(int userId) {
                return (int) storedNotifs.stream()
                        .filter(n -> ((Number) n.get("recipient_user_id")).intValue() == userId && !Boolean.TRUE.equals(n.get("is_read")))
                        .count();
            }

            @Override
            public void markRead(int userId, long notificationId) throws SQLException {
                for (Map<String, Object> n : storedNotifs) {
                    if (((Number) n.get("notification_id")).longValue() == notificationId
                            && ((Number) n.get("recipient_user_id")).intValue() == userId) {
                        n.put("is_read", true);
                        return;
                    }
                }
                throw new SQLException("Notification not found");
            }

            @Override
            public void markAllRead(int userId) {
                for (Map<String, Object> n : storedNotifs) {
                    if (((Number) n.get("recipient_user_id")).intValue() == userId) {
                        n.put("is_read", true);
                    }
                }
            }
        });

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
                        pool.execute(new ClientHandler(server.accept(), auth, new AdminService(), chatService, notifService));
                    } catch (IOException ignored) {
                        break;
                    }
                }
            });
            accept.setDaemon(true);
            accept.start();

            // 1. Admin cannot access private chat conversations or send chat messages
            try (SSLSocket s = connect(clientCtx, "127.0.0.1", port)) {
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                String adminToken = login(out, in, "admin1");
                ProtocolCodec.write(out, new Request(ActionType.GET_CHAT_CONVERSATIONS, 1, adminToken, Map.of()));
                assertFalse(ProtocolCodec.read(in, Response.class).success());

                ProtocolCodec.write(out, new Request(ActionType.GET_UNREAD_COUNTS, 1, adminToken, Map.of()));
                Response counts = ProtocolCodec.read(in, Response.class);
                assertTrue(counts.success());
                assertEquals(0, ((Number) asMap(counts.data()).get("unreadMessages")).intValue());
            }

            // 2. Student1 messages Instructor1 (succeeds), cannot message unrelated Instructor2, sees own grade notification
            try (SSLSocket s = connect(clientCtx, "127.0.0.1", port)) {
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                String s1Token = login(out, in, "student1");

                ProtocolCodec.write(out, new Request(ActionType.SEND_CHAT_MESSAGE, 10, s1Token,
                        Map.of("peerUserId", 20, "content", "Question about lab 2")));
                Response sent = ProtocolCodec.read(in, Response.class);
                assertTrue(sent.success());
                assertEquals(10, ((Number) asMap(sent.data()).get("sender_user_id")).intValue());

                ProtocolCodec.write(out, new Request(ActionType.SEND_CHAT_MESSAGE, 10, s1Token,
                        Map.of("peerUserId", 21, "content", "Unrelated instructor")));
                assertFalse(ProtocolCodec.read(in, Response.class).success());

                ProtocolCodec.write(out, new Request(ActionType.GET_NOTIFICATIONS, 10, s1Token, Map.of()));
                Response notifs = ProtocolCodec.read(in, Response.class);
                assertTrue(notifs.success());
                assertEquals(1, asMapList(asMap(notifs.data()).get("items")).size());
            }

            // 3. Unrelated Student2 cannot read Student1's conversation or mark Student1's notification read
            try (SSLSocket s = connect(clientCtx, "127.0.0.1", port)) {
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                String s2Token = login(out, in, "student2");

                ProtocolCodec.write(out, new Request(ActionType.GET_CHAT_MESSAGES, 11, s2Token,
                        Map.of("conversationId", 100L)));
                assertFalse(ProtocolCodec.read(in, Response.class).success());

                ProtocolCodec.write(out, new Request(ActionType.MARK_NOTIFICATION_READ, 11, s2Token,
                        Map.of("notificationId", 1L)));
                assertFalse(ProtocolCodec.read(in, Response.class).success());
            }

            // 4. Instructor1 connects (even after Student1 disconnected) and reads persisted message + marks read
            try (SSLSocket s = connect(clientCtx, "127.0.0.1", port)) {
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                String i1Token = login(out, in, "instructor1");

                ProtocolCodec.write(out, new Request(ActionType.GET_UNREAD_COUNTS, 20, i1Token, Map.of()));
                Response counts = ProtocolCodec.read(in, Response.class);
                assertEquals(1, ((Number) asMap(counts.data()).get("unreadMessages")).intValue());

                ProtocolCodec.write(out, new Request(ActionType.GET_CHAT_MESSAGES, 20, i1Token,
                        Map.of("conversationId", 100L)));
                Response msgs = ProtocolCodec.read(in, Response.class);
                assertTrue(msgs.success());
                assertEquals("Question about lab 2", asMapList(asMap(msgs.data()).get("items")).get(0).get("content"));

                ProtocolCodec.write(out, new Request(ActionType.GET_UNREAD_COUNTS, 20, i1Token, Map.of()));
                Response afterRead = ProtocolCodec.read(in, Response.class);
                assertEquals(0, ((Number) asMap(afterRead.data()).get("unreadMessages")).intValue());
            }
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
