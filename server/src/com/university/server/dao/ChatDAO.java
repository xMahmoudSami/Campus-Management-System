package com.university.server.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Persistence and relationship-enforced authorization for Student-Instructor chat.
 */
public class ChatDAO {
    public static final int MAX_MESSAGE_LENGTH = 2000;
    private static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    // List eligible course counterparts, shared courses, last message preview, and unread counts
    public Map<String, Object> listConversations(int userId, String role) throws SQLException {
        String normalizedRole = normalizeParticipantRole(role);
        String sql;
        if ("STUDENT".equals(normalizedRole)) {
            sql = "SELECT iu.user_id AS peer_user_id, iu.full_name AS peer_name, 'INSTRUCTOR' AS peer_role, "
                    + "i.department AS peer_department, "
                    + "GROUP_CONCAT(DISTINCT c.course_name ORDER BY c.course_name SEPARATOR ', ') AS shared_courses, "
                    + "conv.conversation_id, "
                    + "(SELECT m.content FROM Messages m WHERE m.conversation_id = conv.conversation_id "
                    + " ORDER BY m.sent_at DESC, m.message_id DESC LIMIT 1) AS last_message, "
                    + "(SELECT m.sent_at FROM Messages m WHERE m.conversation_id = conv.conversation_id "
                    + " ORDER BY m.sent_at DESC, m.message_id DESC LIMIT 1) AS last_sent_at, "
                    + "COALESCE((SELECT COUNT(*) FROM Messages m WHERE m.conversation_id = conv.conversation_id "
                    + " AND m.sender_user_id <> ? AND m.is_read = FALSE), 0) AS unread_count "
                    + "FROM Enrollments e "
                    + "JOIN Students s ON s.student_id = e.student_id "
                    + "JOIN Courses c ON c.course_id = e.course_id "
                    + "JOIN Instructors i ON i.instructor_id = c.instructor_id "
                    + "JOIN Users iu ON iu.user_id = i.user_id "
                    + "LEFT JOIN Conversations conv ON conv.student_user_id = s.user_id AND conv.instructor_user_id = iu.user_id "
                    + "WHERE s.user_id = ? AND e.status = 'ACTIVE' "
                    + "GROUP BY iu.user_id, iu.full_name, i.department, conv.conversation_id "
                    + "ORDER BY (last_sent_at IS NULL) ASC, last_sent_at DESC, iu.full_name ASC";
        } else {
            sql = "SELECT su.user_id AS peer_user_id, su.full_name AS peer_name, 'STUDENT' AS peer_role, "
                    + "s.department AS peer_department, "
                    + "GROUP_CONCAT(DISTINCT c.course_name ORDER BY c.course_name SEPARATOR ', ') AS shared_courses, "
                    + "conv.conversation_id, "
                    + "(SELECT m.content FROM Messages m WHERE m.conversation_id = conv.conversation_id "
                    + " ORDER BY m.sent_at DESC, m.message_id DESC LIMIT 1) AS last_message, "
                    + "(SELECT m.sent_at FROM Messages m WHERE m.conversation_id = conv.conversation_id "
                    + " ORDER BY m.sent_at DESC, m.message_id DESC LIMIT 1) AS last_sent_at, "
                    + "COALESCE((SELECT COUNT(*) FROM Messages m WHERE m.conversation_id = conv.conversation_id "
                    + " AND m.sender_user_id <> ? AND m.is_read = FALSE), 0) AS unread_count "
                    + "FROM Enrollments e "
                    + "JOIN Students s ON s.student_id = e.student_id "
                    + "JOIN Users su ON su.user_id = s.user_id "
                    + "JOIN Courses c ON c.course_id = e.course_id "
                    + "JOIN Instructors i ON i.instructor_id = c.instructor_id "
                    + "LEFT JOIN Conversations conv ON conv.student_user_id = su.user_id AND conv.instructor_user_id = i.user_id "
                    + "WHERE i.user_id = ? AND e.status = 'ACTIVE' "
                    + "GROUP BY su.user_id, su.full_name, s.department, conv.conversation_id "
                    + "ORDER BY (last_sent_at IS NULL) ASC, last_sent_at DESC, su.full_name ASC";
        }

        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, userId);
            p.setInt(2, userId);
            List<Map<String, Object>> items = new ArrayList<>();
            int totalUnread = 0;
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("peer_user_id", r.getInt("peer_user_id"));
                    row.put("peer_name", r.getString("peer_name"));
                    row.put("peer_role", r.getString("peer_role"));
                    row.put("peer_department", r.getString("peer_department"));
                    row.put("shared_courses", r.getString("shared_courses"));
                    row.put("conversation_id", r.getObject("conversation_id"));
                    row.put("last_message", Objects.toString(r.getString("last_message"), ""));
                    Timestamp ts = r.getTimestamp("last_sent_at");
                    row.put("last_sent_at", ts == null ? "" : TS_FMT.format(ts.toInstant()));
                    int unread = r.getInt("unread_count");
                    row.put("unread_count", unread);
                    totalUnread += unread;
                    items.add(row);
                }
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("conversations", items);
            out.put("totalUnread", totalUnread);
            return out;
        }
    }

    // Fetch paginated messages for an authorized conversation and mark incoming messages read
    public Map<String, Object> getMessages(
            int userId,
            String role,
            long conversationId,
            int peerUserId,
            int limit,
            int offset) throws SQLException {
        String normalizedRole = normalizeParticipantRole(role);
        int safeLimit = Math.max(1, Math.min(100, limit));
        int safeOffset = Math.max(0, offset);

        try (Connection c = DatabaseConnection.open()) {
            c.setAutoCommit(false);
            try {
                long resolvedConvId = resolveAuthorizedConversation(c, userId, normalizedRole, conversationId, peerUserId, false);
                if (resolvedConvId < 1) {
                    c.commit();
                    return Map.of("conversationId", 0L, "items", List.of(), "total", 0L, "hasMore", false);
                }

                // Mark incoming messages & chat notifications read when opening/polling active conversation
                try (PreparedStatement mark = c.prepareStatement(
                        "UPDATE Messages SET is_read = TRUE, read_at = CURRENT_TIMESTAMP "
                                + "WHERE conversation_id = ? AND sender_user_id <> ? AND is_read = FALSE")) {
                    mark.setLong(1, resolvedConvId);
                    mark.setInt(2, userId);
                    mark.executeUpdate();
                }
                NotificationDAO.markConversationNotificationsRead(c, userId, resolvedConvId);

                long total;
                try (PreparedStatement cnt = c.prepareStatement(
                        "SELECT COUNT(*) FROM Messages WHERE conversation_id = ?")) {
                    cnt.setLong(1, resolvedConvId);
                    try (ResultSet r = cnt.executeQuery()) {
                        r.next();
                        total = r.getLong(1);
                    }
                }

                String q = "SELECT m.message_id, m.conversation_id, m.sender_user_id, u.full_name AS sender_name, "
                        + "m.content, m.sent_at, m.is_read "
                        + "FROM Messages m JOIN Users u ON u.user_id = m.sender_user_id "
                        + "WHERE m.conversation_id = ? "
                        + "ORDER BY m.sent_at DESC, m.message_id DESC LIMIT ? OFFSET ?";
                List<Map<String, Object>> items = new ArrayList<>();
                try (PreparedStatement p = c.prepareStatement(q)) {
                    p.setLong(1, resolvedConvId);
                    p.setInt(2, safeLimit);
                    p.setInt(3, safeOffset);
                    try (ResultSet r = p.executeQuery()) {
                        while (r.next()) {
                            Map<String, Object> row = new LinkedHashMap<>();
                            row.put("message_id", r.getLong("message_id"));
                            row.put("conversation_id", r.getLong("conversation_id"));
                            row.put("sender_user_id", r.getInt("sender_user_id"));
                            row.put("sender_name", r.getString("sender_name"));
                            row.put("content", r.getString("content"));
                            Timestamp ts = r.getTimestamp("sent_at");
                            row.put("sent_at", ts == null ? "" : TS_FMT.format(ts.toInstant()));
                            row.put("is_read", r.getBoolean("is_read"));
                            items.add(row);
                        }
                    }
                }
                Collections.reverse(items);
                c.commit();

                Map<String, Object> out = new LinkedHashMap<>();
                out.put("conversationId", resolvedConvId);
                out.put("items", items);
                out.put("total", total);
                out.put("hasMore", safeOffset + items.size() < total);
                return out;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            } catch (RuntimeException e) {
                c.rollback();
                throw new SQLException(e);
            }
        }
    }

    // Validate, persist, and notify recipient of a new message within one transaction
    public Map<String, Object> sendMessage(
            int senderUserId,
            String senderRole,
            String senderName,
            long conversationId,
            int peerUserId,
            String rawContent) throws SQLException {
        String normalizedRole = normalizeParticipantRole(senderRole);
        String content = validateMessageContent(rawContent);

        try (Connection c = DatabaseConnection.open()) {
            c.setAutoCommit(false);
            try {
                long resolvedConvId = resolveAuthorizedConversation(c, senderUserId, normalizedRole, conversationId, peerUserId, true);
                int recipientUserId = findOtherParticipant(c, resolvedConvId, senderUserId);

                long msgId;
                String insert = "INSERT INTO Messages(conversation_id, sender_user_id, content) VALUES (?, ?, ?)";
                try (PreparedStatement p = c.prepareStatement(insert, Statement.RETURN_GENERATED_KEYS)) {
                    p.setLong(1, resolvedConvId);
                    p.setInt(2, senderUserId);
                    p.setString(3, content);
                    p.executeUpdate();
                    try (ResultSet g = p.getGeneratedKeys()) {
                        g.next();
                        msgId = g.getLong(1);
                    }
                }

                try (PreparedStatement touch = c.prepareStatement(
                        "UPDATE Conversations SET updated_at = CURRENT_TIMESTAMP WHERE conversation_id = ?")) {
                    touch.setLong(1, resolvedConvId);
                    touch.executeUpdate();
                }

                String displaySender = (senderName == null || senderName.isBlank()) ? "User" : senderName.trim();
                String preview = content.length() > 140 ? content.substring(0, 140) + "..." : content;
                NotificationDAO.create(
                        c,
                        recipientUserId,
                        "CHAT_MESSAGE",
                        "New message from " + displaySender,
                        preview,
                        "CONVERSATION",
                        resolvedConvId
                );

                c.commit();

                Map<String, Object> out = new LinkedHashMap<>();
                out.put("message_id", msgId);
                out.put("conversation_id", resolvedConvId);
                out.put("sender_user_id", senderUserId);
                out.put("sender_name", displaySender);
                out.put("content", content);
                out.put("is_read", false);
                return out;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            } catch (RuntimeException e) {
                c.rollback();
                throw new SQLException(e);
            }
        }
    }

    public static String validateMessageContent(String rawContent) throws SQLException {
        if (rawContent == null || rawContent.trim().isEmpty()) {
            throw new SQLException("Message cannot be empty");
        }
        String trimmed = rawContent.trim();
        if (trimmed.length() > MAX_MESSAGE_LENGTH) {
            throw new SQLException("Message must be " + MAX_MESSAGE_LENGTH + " characters or fewer");
        }
        return trimmed;
    }

    static String normalizeParticipantRole(String role) throws SQLException {
        String r = Objects.toString(role, "").trim().toUpperCase(Locale.ROOT);
        if (!"STUDENT".equals(r) && !"INSTRUCTOR".equals(r)) {
            throw new SQLException("Chat is restricted to enrolled students and their instructors");
        }
        return r;
    }

    private long resolveAuthorizedConversation(
            Connection c,
            int userId,
            String role,
            long conversationId,
            int peerUserId,
            boolean createIfMissing) throws SQLException {
        if (conversationId > 0) {
            String sql = "SELECT student_user_id, instructor_user_id FROM Conversations WHERE conversation_id = ?";
            try (PreparedStatement p = c.prepareStatement(sql)) {
                p.setLong(1, conversationId);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) {
                        throw new SQLException("Conversation not found");
                    }
                    int studentUserId = r.getInt("student_user_id");
                    int instructorUserId = r.getInt("instructor_user_id");
                    if (userId != studentUserId && userId != instructorUserId) {
                        throw new SQLException("You are not a participant in this conversation");
                    }
                    if (createIfMissing && !hasAcademicRelationship(c, studentUserId, instructorUserId)) {
                        throw new SQLException("Messaging requires an active course enrollment between student and instructor");
                    }
                    return conversationId;
                }
            }
        }

        if (peerUserId < 1 || peerUserId == userId) {
            throw new SQLException("Choose a valid recipient");
        }
        int studentUserId = "STUDENT".equals(role) ? userId : peerUserId;
        int instructorUserId = "STUDENT".equals(role) ? peerUserId : userId;

        if (!hasAcademicRelationship(c, studentUserId, instructorUserId)) {
            throw new SQLException("You can only message instructors or students from your active courses");
        }

        String find = "SELECT conversation_id FROM Conversations WHERE student_user_id = ? AND instructor_user_id = ?";
        try (PreparedStatement p = c.prepareStatement(find)) {
            p.setInt(1, studentUserId);
            p.setInt(2, instructorUserId);
            try (ResultSet r = p.executeQuery()) {
                if (r.next()) {
                    return r.getLong(1);
                }
            }
        }

        if (!createIfMissing) {
            return 0L;
        }

        String create = "INSERT INTO Conversations(student_user_id, instructor_user_id) VALUES (?, ?) "
                + "ON DUPLICATE KEY UPDATE conversation_id = LAST_INSERT_ID(conversation_id)";
        try (PreparedStatement p = c.prepareStatement(create, Statement.RETURN_GENERATED_KEYS)) {
            p.setInt(1, studentUserId);
            p.setInt(2, instructorUserId);
            p.executeUpdate();
            try (ResultSet g = p.getGeneratedKeys()) {
                g.next();
                return g.getLong(1);
            }
        }
    }

    // Ensure sender and recipient share an active course enrollment
    private boolean hasAcademicRelationship(Connection c, int studentUserId, int instructorUserId) throws SQLException {
        String sql = "SELECT 1 "
                + "FROM Enrollments e "
                + "JOIN Students s ON s.student_id = e.student_id "
                + "JOIN Courses c ON c.course_id = e.course_id "
                + "JOIN Instructors i ON i.instructor_id = c.instructor_id "
                + "WHERE s.user_id = ? AND i.user_id = ? AND e.status = 'ACTIVE' "
                + "LIMIT 1";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, studentUserId);
            p.setInt(2, instructorUserId);
            try (ResultSet r = p.executeQuery()) {
                return r.next();
            }
        }
    }

    private int findOtherParticipant(Connection c, long conversationId, int currentUserId) throws SQLException {
        String sql = "SELECT student_user_id, instructor_user_id FROM Conversations WHERE conversation_id = ?";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setLong(1, conversationId);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    throw new SQLException("Conversation not found");
                }
                int studentUid = r.getInt("student_user_id");
                int instructorUid = r.getInt("instructor_user_id");
                return currentUserId == studentUid ? instructorUid : studentUid;
            }
        }
    }
}
