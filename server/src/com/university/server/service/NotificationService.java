package com.university.server.service;

import com.university.server.dao.NotificationDAO;

import java.sql.SQLException;
import java.util.Map;

public class NotificationService {
    private final NotificationDAO dao;

    public NotificationService() {
        this(new NotificationDAO());
    }

    public NotificationService(NotificationDAO dao) {
        this.dao = dao;
    }

    public Map<String, Object> listForUser(int userId, int limit, int offset) throws SQLException {
        return dao.listForUser(userId, limit, offset);
    }

    public int unreadCount(int userId) throws SQLException {
        return dao.unreadCount(userId);
    }

    public void markRead(int userId, long notificationId) throws SQLException {
        dao.markRead(userId, notificationId);
    }

    public void markAllRead(int userId) throws SQLException {
        dao.markAllRead(userId);
    }
}
