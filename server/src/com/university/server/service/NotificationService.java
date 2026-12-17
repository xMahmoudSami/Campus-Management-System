package com.university.server.service;

import com.university.server.dao.NotificationDAO;

import java.sql.SQLException;
import java.util.Map;

// Service facade for user-scoped academic and chat notifications
public class NotificationService {
    private final NotificationDAO dao;

    public NotificationService() {
        this(new NotificationDAO());
    }

    public NotificationService(NotificationDAO dao) {
        this.dao = dao;
    }

    // List paginated notifications for the authenticated user
    public Map<String, Object> listForUser(int userId, int limit, int offset) throws SQLException {
        return dao.listForUser(userId, limit, offset);
    }

    // Count unread notifications for sidebar badge polling
    public int unreadCount(int userId) throws SQLException {
        return dao.unreadCount(userId);
    }

    // Mark a single notification as read if owned by userId
    public void markRead(int userId, long notificationId) throws SQLException {
        dao.markRead(userId, notificationId);
    }

    // Mark all unread notifications for userId as read
    public void markAllRead(int userId) throws SQLException {
        dao.markAllRead(userId);
    }
}
