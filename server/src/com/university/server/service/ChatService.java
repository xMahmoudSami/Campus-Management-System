package com.university.server.service;

import com.university.server.dao.ChatDAO;

import java.sql.SQLException;
import java.util.Map;

// Service facade for student-instructor private messaging
public class ChatService {
    private final ChatDAO dao;

    public ChatService() {
        this(new ChatDAO());
    }

    public ChatService(ChatDAO dao) {
        this.dao = dao;
    }

    // List eligible course contacts and conversation previews
    public Map<String, Object> listConversations(int userId, String role) throws SQLException {
        return dao.listConversations(userId, role);
    }

    // Fetch paginated messages and mark incoming ones read
    public Map<String, Object> getMessages(
            int userId,
            String role,
            long conversationId,
            int peerUserId,
            int limit,
            int offset) throws SQLException {
        return dao.getMessages(userId, role, conversationId, peerUserId, limit, offset);
    }

    public Map<String, Object> sendMessage(
            int senderUserId,
            String senderRole,
            String senderName,
            long conversationId,
            int peerUserId,
            String content) throws SQLException {
        return dao.sendMessage(senderUserId, senderRole, senderName, conversationId, peerUserId, content);
    }
}
