package com.university.server.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Persistence and querying for user-scoped notifications.
 */
public class NotificationDAO {
    private static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    // Create a notification inside an existing transaction (deduplicating unread chat alerts)
    public static void create(
            Connection c,
            int recipientUserId,
            String type,
            String title,
            String description,
            String entityType,
            Long entityId) throws SQLException {
        if (c == null || recipientUserId < 1 || type == null || type.isBlank()) {
            return;
        }
        String safeTitle = truncate(Objects.toString(title, "").trim(), 150);
        String safeDesc = truncate(Objects.toString(description, "").trim(), 500);
        if (safeTitle.isBlank() || safeDesc.isBlank()) {
            return;
        }

        // Prevent duplicate unread chat alert spam for the same conversation
        if ("CHAT_MESSAGE".equals(type) && entityId != null && entityId > 0) {
            String findUnread = "SELECT notification_id FROM Notifications "
                    + "WHERE recipient_user_id = ? AND notification_type = 'CHAT_MESSAGE' "
                    + "AND related_entity_id = ? AND is_read = FALSE "
                    + "ORDER BY notification_id DESC LIMIT 1";
            try (PreparedStatement p = c.prepareStatement(findUnread)) {
                p.setInt(1, recipientUserId);
                p.setLong(2, entityId);
                try (ResultSet r = p.executeQuery()) {
                    if (r.next()) {
                        long existingId = r.getLong(1);
                        try (PreparedStatement upd = c.prepareStatement(
                                "UPDATE Notifications SET title = ?, description = ?, created_at = CURRENT_TIMESTAMP WHERE notification_id = ?")) {
                            upd.setString(1, safeTitle);
                            upd.setString(2, safeDesc);
                            upd.setLong(3, existingId);
                            upd.executeUpdate();
                        }
                        return;
                    }
                }
            }
        }

        String sql = "INSERT INTO Notifications "
                + "(recipient_user_id, notification_type, title, description, related_entity_type, related_entity_id) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, recipientUserId);
            p.setString(2, type);
            p.setString(3, safeTitle);
            p.setString(4, safeDesc);
            if (entityType == null || entityType.isBlank()) {
                p.setNull(5, Types.VARCHAR);
            } else {
                p.setString(5, truncate(entityType, 40));
            }
            if (entityId == null || entityId < 1) {
                p.setNull(6, Types.BIGINT);
            } else {
                p.setLong(6, entityId);
            }
            p.executeUpdate();
        }
    }

    // Clear unread chat notifications when the recipient opens the conversation
    public static void markConversationNotificationsRead(Connection c, int recipientUserId, long conversationId)
            throws SQLException {
        if (c == null || recipientUserId < 1 || conversationId < 1) {
            return;
        }
        String sql = "UPDATE Notifications SET is_read = TRUE, read_at = CURRENT_TIMESTAMP "
                + "WHERE recipient_user_id = ? AND notification_type = 'CHAT_MESSAGE' "
                + "AND related_entity_id = ? AND is_read = FALSE";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, recipientUserId);
            p.setLong(2, conversationId);
            p.executeUpdate();
        }
    }

    // Return newest-first paginated notifications scoped to recipientUserId
    public Map<String, Object> listForUser(int userId, int limit, int offset) throws SQLException {
        int safeLimit = Math.max(1, Math.min(100, limit));
        int safeOffset = Math.max(0, offset);
        try (Connection c = DatabaseConnection.open()) {
            long total;
            try (PreparedStatement p = c.prepareStatement(
                    "SELECT COUNT(*) FROM Notifications WHERE recipient_user_id = ?")) {
                p.setInt(1, userId);
                try (ResultSet r = p.executeQuery()) {
                    r.next();
                    total = r.getLong(1);
                }
            }

            int unreadCount;
            try (PreparedStatement p = c.prepareStatement(
                    "SELECT COUNT(*) FROM Notifications WHERE recipient_user_id = ? AND is_read = FALSE")) {
                p.setInt(1, userId);
                try (ResultSet r = p.executeQuery()) {
                    r.next();
                    unreadCount = r.getInt(1);
                }
            }

            String q = "SELECT notification_id, notification_type, title, description, "
                    + "related_entity_type, related_entity_id, is_read, created_at "
                    + "FROM Notifications WHERE recipient_user_id = ? "
                    + "ORDER BY created_at DESC, notification_id DESC LIMIT ? OFFSET ?";
            List<Map<String, Object>> items = new ArrayList<>();
            try (PreparedStatement p = c.prepareStatement(q)) {
                p.setInt(1, userId);
                p.setInt(2, safeLimit);
                p.setInt(3, safeOffset);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("notification_id", r.getLong("notification_id"));
                        row.put("notification_type", r.getString("notification_type"));
                        row.put("title", r.getString("title"));
                        row.put("description", r.getString("description"));
                        row.put("related_entity_type", r.getString("related_entity_type"));
                        row.put("related_entity_id", r.getObject("related_entity_id"));
                        row.put("is_read", r.getBoolean("is_read"));
                        Timestamp ts = r.getTimestamp("created_at");
                        row.put("created_at", ts == null ? "" : TS_FMT.format(ts.toInstant()));
                        items.add(row);
                    }
                }
            }

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("items", items);
            out.put("total", total);
            out.put("unreadCount", unreadCount);
            out.put("limit", safeLimit);
            out.put("offset", safeOffset);
            out.put("hasMore", safeOffset + items.size() < total);
            return out;
        }
    }

    public int unreadCount(int userId) throws SQLException {
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(
                     "SELECT COUNT(*) FROM Notifications WHERE recipient_user_id = ? AND is_read = FALSE")) {
            p.setInt(1, userId);
            try (ResultSet r = p.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        }
    }

    // Mark a single notification read only if owned by userId
    public void markRead(int userId, long notificationId) throws SQLException {
        if (notificationId < 1) {
            throw new SQLException("Choose a valid notification");
        }
        String sql = "UPDATE Notifications SET is_read = TRUE, read_at = CURRENT_TIMESTAMP "
                + "WHERE notification_id = ? AND recipient_user_id = ?";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(sql)) {
            p.setLong(1, notificationId);
            p.setInt(2, userId);
            if (p.executeUpdate() == 0) {
                throw new SQLException("Notification not found");
            }
        }
    }

    public void markAllRead(int userId) throws SQLException {
        String sql = "UPDATE Notifications SET is_read = TRUE, read_at = CURRENT_TIMESTAMP "
                + "WHERE recipient_user_id = ? AND is_read = FALSE";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, userId);
            p.executeUpdate();
        }
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
