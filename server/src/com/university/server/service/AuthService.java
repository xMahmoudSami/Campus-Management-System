package com.university.server.service;

import com.university.server.dao.UserDAO;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class AuthService {
    private final UserDAO users;
    private final Map<String, Map<String, Object>> sessions = new ConcurrentHashMap<>();

    public AuthService() {
        this(new UserDAO());
    }

    public AuthService(UserDAO users) {
        this.users = users;
    }

    public Map<String, Object> login(String username, String password) throws SQLException {
        Map<String, Object> user = users.authenticate(username, password);
        if (user == null) {
            throw new SQLException("Invalid username or password");
        }
        String token = UUID.randomUUID().toString();
        sessions.put(token, user);
        return Map.of("token", token, "user", user);
    }

    public Map<String, Object> session(String token) {
        return token == null ? null : sessions.get(token);
    }

    public void logout(String token) {
        if (token != null) {
            sessions.remove(token);
        }
    }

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
        users.updatePassword(uidNum.intValue(), sessionUsername, newPassword);
    }
}
