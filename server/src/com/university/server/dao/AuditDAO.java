package com.university.server.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Append-only DAO for administrative audit events.
 * Exposes only insert (within an active transaction) and read/query operations.
 */
public class AuditDAO {
    private static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "password", "newpassword", "password_hash", "token", "secret", "keystore", "truststore"
    );

    // Insert an audit event within the caller's active database transaction
    public static void record(
            Connection c,
            Map<String, Object> actor,
            String actionType,
            String entityType,
            Integer entityId,
            String targetLabel,
            String description,
            Map<String, Object> metadata) throws SQLException {
        if (c == null || actor == null) {
            return;
        }
        String adminUsername = Objects.toString(actor.get("username"), "").trim();
        String adminName = Objects.toString(actor.get("full_name"), "").trim();
        if (adminUsername.isBlank()) {
            throw new SQLException("Authenticated administrator identity is missing");
        }
        if (adminName.isBlank()) {
            adminName = adminUsername;
        }
        Object uidObj = actor.get("user_id");
        Integer adminUserId = uidObj instanceof Number n ? n.intValue() : null;

        String sql = "INSERT INTO AuditLogs "
                + "(admin_user_id, admin_username, admin_name, action_type, entity_type, entity_id, target_label, description, metadata_json) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            if (adminUserId == null || adminUserId < 1) {
                p.setNull(1, Types.INTEGER);
            } else {
                p.setInt(1, adminUserId);
            }
            p.setString(2, truncate(adminUsername, 50));
            p.setString(3, truncate(adminName, 100));
            p.setString(4, actionType);
            p.setString(5, entityType);
            if (entityId == null || entityId < 1) {
                p.setNull(6, Types.INTEGER);
            } else {
                p.setInt(6, entityId);
            }
            p.setString(7, truncate(Objects.toString(targetLabel, ""), 150));
            p.setString(8, truncate(Objects.toString(description, ""), 500));
            String json = toSafeJson(metadata);
            if (json == null) {
                p.setNull(9, Types.VARCHAR);
            } else {
                p.setString(9, json);
            }
            p.executeUpdate();
        }
    }

    // Query paginated, filtered audit events newest-first (ADMIN only)
    public Map<String, Object> query(Map<String, Object> filters) throws SQLException {
        int limit = clamp(UserDAO.num(filters, "limit", 25), 1, 100);
        int offset = Math.max(0, UserDAO.num(filters, "offset", 0));

        String adminUsername = UserDAO.str(filters, "adminUsername");
        String actionType = UserDAO.str(filters, "actionType").toUpperCase(Locale.ROOT);
        String entityType = UserDAO.str(filters, "entityType").toUpperCase(Locale.ROOT);
        String keyword = UserDAO.str(filters, "keyword");
        String fromDate = UserDAO.str(filters, "fromDate");
        String toDate = UserDAO.str(filters, "toDate");

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (!adminUsername.isBlank() && !"ALL".equalsIgnoreCase(adminUsername)) {
            where.append(" AND admin_username = ?");
            params.add(adminUsername);
        }
        if (Set.of("CREATE", "UPDATE", "DELETE").contains(actionType)) {
            where.append(" AND action_type = ?");
            params.add(actionType);
        }
        if (Set.of("USER", "COURSE", "ENROLLMENT", "GRADE", "SYSTEM").contains(entityType)) {
            where.append(" AND entity_type = ?");
            params.add(entityType);
        }
        if (!fromDate.isBlank()) {
            LocalDate d = parseDate(fromDate, "fromDate");
            where.append(" AND created_at >= ?");
            params.add(Timestamp.valueOf(d.atStartOfDay()));
        }
        if (!toDate.isBlank()) {
            LocalDate d = parseDate(toDate, "toDate");
            where.append(" AND created_at < ?");
            params.add(Timestamp.valueOf(d.plusDays(1).atStartOfDay()));
        }
        if (!keyword.isBlank()) {
            String like = "%" + keyword.toLowerCase(Locale.ROOT) + "%";
            where.append(" AND (LOWER(admin_name) LIKE ? OR LOWER(admin_username) LIKE ? OR LOWER(target_label) LIKE ? OR LOWER(description) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }

        try (Connection c = DatabaseConnection.open()) {
            long total;
            String countSql = "SELECT COUNT(*) FROM AuditLogs" + where;
            try (PreparedStatement p = c.prepareStatement(countSql)) {
                bindParams(p, params);
                try (ResultSet r = p.executeQuery()) {
                    r.next();
                    total = r.getLong(1);
                }
            }

            String dataSql = "SELECT audit_id, admin_user_id, admin_username, admin_name, action_type, entity_type, "
                    + "entity_id, target_label, description, metadata_json, created_at "
                    + "FROM AuditLogs" + where + " ORDER BY created_at DESC, audit_id DESC LIMIT ? OFFSET ?";
            List<Map<String, Object>> items = new ArrayList<>();
            try (PreparedStatement p = c.prepareStatement(dataSql)) {
                int nextIdx = bindParams(p, params);
                p.setInt(nextIdx, limit);
                p.setInt(nextIdx + 1, offset);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("audit_id", r.getLong("audit_id"));
                        row.put("admin_user_id", r.getObject("admin_user_id"));
                        row.put("admin_username", r.getString("admin_username"));
                        row.put("admin_name", r.getString("admin_name"));
                        row.put("action_type", r.getString("action_type"));
                        row.put("entity_type", r.getString("entity_type"));
                        row.put("entity_id", r.getObject("entity_id"));
                        row.put("target_label", r.getString("target_label"));
                        row.put("description", r.getString("description"));
                        row.put("metadata_json", r.getString("metadata_json"));
                        Timestamp ts = r.getTimestamp("created_at");
                        row.put("created_at", ts == null ? "" : TS_FMT.format(ts.toInstant()));
                        items.add(row);
                    }
                }
            }

            List<Map<String, Object>> admins = new ArrayList<>();
            String adminSql = "SELECT admin_username, MAX(admin_name) AS admin_name FROM AuditLogs "
                    + "GROUP BY admin_username ORDER BY admin_name";
            try (PreparedStatement p = c.prepareStatement(adminSql);
                 ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Map<String, Object> a = new LinkedHashMap<>();
                    a.put("admin_username", r.getString("admin_username"));
                    a.put("admin_name", r.getString("admin_name"));
                    admins.add(a);
                }
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("items", items);
            result.put("total", total);
            result.put("limit", limit);
            result.put("offset", offset);
            result.put("hasMore", offset + items.size() < total);
            result.put("admins", admins);
            return result;
        }
    }

    private static int bindParams(PreparedStatement p, List<Object> params) throws SQLException {
        int idx = 1;
        for (Object param : params) {
            if (param instanceof Timestamp ts) {
                p.setTimestamp(idx++, ts);
            } else {
                p.setString(idx++, Objects.toString(param, ""));
            }
        }
        return idx;
    }

    private static LocalDate parseDate(String raw, String field) throws SQLException {
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new SQLException("Invalid " + field + " format (expected YYYY-MM-DD)");
        }
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    // Serialize safe metadata keys to JSON while stripping any sensitive fields
    static String toSafeJson(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : metadata.entrySet()) {
            String key = e.getKey() == null ? "" : e.getKey().trim();
            if (key.isEmpty() || SENSITIVE_KEYS.contains(key.toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(escapeJson(key)).append("\":");
            Object v = e.getValue();
            if (v == null) {
                sb.append("null");
            } else if (v instanceof Number || v instanceof Boolean) {
                sb.append(v);
            } else {
                sb.append('"').append(escapeJson(v.toString())).append('"');
            }
        }
        if (first) {
            return null;
        }
        sb.append('}');
        return sb.toString();
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
