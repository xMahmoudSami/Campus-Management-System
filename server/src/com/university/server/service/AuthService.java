package com.university.server.service;

import com.university.server.dao.UserDAO;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class AuthService {
    private final UserDAO users = new UserDAO();
    private final Map<String, Map<String, Object>> sessions = new ConcurrentHashMap<>();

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
}
