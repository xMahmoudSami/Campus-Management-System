package com.university.server.service;

import com.university.server.dao.UserDAO;

import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

// Manages authenticated user sessions, active connection tracking, and self-service password updates
public class AuthService {
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private static final class ActiveSession {
        final Map<String, Object> user;
        final Instant connectedAt;
        final BooleanSupplier aliveCheck;

        ActiveSession(Map<String, Object> user, Instant connectedAt, BooleanSupplier aliveCheck) {
            this.user = user;
            this.connectedAt = connectedAt;
            this.aliveCheck = aliveCheck;
        }

        boolean isAlive() {
            return aliveCheck == null || aliveCheck.getAsBoolean();
        }
    }

    private final UserDAO users;
    private final Map<String, ActiveSession> sessions = new ConcurrentHashMap<>();

    public AuthService() {
        this(new UserDAO());
    }

    public AuthService(UserDAO users) {
        this.users = users;
    }

    public Map<String, Object> login(String username, String password) throws SQLException {
        return login(username, password, () -> true);
    }

    // Authenticate credentials and register a new live session
    public Map<String, Object> login(String username, String password, BooleanSupplier aliveCheck)
            throws SQLException {
        Map<String, Object> user = users.authenticate(username, password);
        if (user == null) {
            throw new SQLException("Invalid username or password");
        }
        String token = UUID.randomUUID().toString();
        sessions.put(token, new ActiveSession(user, Instant.now(), aliveCheck));
        return Map.of("token", token, "user", user);
    }

    // Look up session by token and prune it if the underlying socket closed
    public Map<String, Object> session(String token) {
        if (token == null) {
            return null;
        }
        ActiveSession active = sessions.get(token);
        if (active == null) {
            return null;
        }
        if (!active.isAlive()) {
            sessions.remove(token, active);
            return null;
        }
        return active.user;
    }

    // Remove session token on explicit sign-out or disconnect
    public void logout(String token) {
        if (token != null) {
            sessions.remove(token);
        }
    }

    // Aggregate live sessions per user for the Admin Connected Users monitor
    public List<Map<String, Object>> connectedUsers() {
        Map<Integer, ActiveAggregate> byUser = new LinkedHashMap<>();
        for (var entry : sessions.entrySet()) {
            ActiveSession active = entry.getValue();
            if (!active.isAlive()) {
                sessions.remove(entry.getKey(), active);
                continue;
            }
            Map<String, Object> u = active.user;
            Object uidObj = u.get("user_id");
            if (!(uidObj instanceof Number uidNum)) {
                continue;
            }
            int uid = uidNum.intValue();
            byUser.compute(uid, (k, existing) -> {
                if (existing == null) {
                    return new ActiveAggregate(
                            uid,
                            String.valueOf(u.getOrDefault("username", "")),
                            String.valueOf(u.getOrDefault("full_name", "")),
                            String.valueOf(u.getOrDefault("role", "")),
                            active.connectedAt,
                            1
                    );
                }
                Instant earliest = active.connectedAt.isBefore(existing.connectedAt)
                        ? active.connectedAt
                        : existing.connectedAt;
                return new ActiveAggregate(
                        existing.userId,
                        existing.username,
                        existing.fullName,
                        existing.role,
                        earliest,
                        existing.connectionCount + 1
                );
            });
        }

        List<ActiveAggregate> list = new ArrayList<>(byUser.values());
        list.sort(Comparator.comparing((ActiveAggregate a) -> a.connectedAt).thenComparing(a -> a.username));

        List<Map<String, Object>> out = new ArrayList<>(list.size());
        for (ActiveAggregate a : list) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("user_id", a.userId);
            row.put("username", a.username);
            row.put("full_name", a.fullName);
            row.put("role", a.role);
            row.put("connected_at", TIME_FMT.format(a.connectedAt));
            row.put("active_connections", a.connectionCount);
            row.put("status", a.connectionCount > 1
                    ? "Connected (" + a.connectionCount + " sessions)"
                    : "Connected");
            out.add(row);
        }
        return out;
    }

    private record ActiveAggregate(
            int userId,
            String username,
            String fullName,
            String role,
            Instant connectedAt,
            int connectionCount
    ) {}

    // Update the authenticated user's own password after verifying username match
    public void changePassword(Map<String, Object> sessionUser, String submittedUsername, String newPassword)
            throws SQLException {
        if (sessionUser == null) {
            throw new SQLException("Session expired. Please sign in again.");
        }
        Object uidObj = sessionUser.get("user_id");
        String sessionUsername = sessionUser.get("username") == null ? "" : sessionUser.get("username").toString();
        if (!(uidObj instanceof Number uidNum) || sessionUsername.isBlank()) {
            throw new SQLException("Invalid session state");
        }
        if (submittedUsername == null || !submittedUsername.trim().equals(sessionUsername)) {
            throw new SQLException("Username does not match the signed-in account");
        }
        users.updatePassword(uidNum.intValue(), sessionUsername, newPassword, sessionUser);
    }
}
