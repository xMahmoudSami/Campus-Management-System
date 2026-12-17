package com.university.shared.protocol;

// Supported TCP protocol operations between JavaFX client and server
public enum ActionType {
    // Authentication & account self-service
    LOGIN,
    LOGOUT,
    GET_PROFILE,
    UPDATE_PROFILE,
    // Student & catalog operations
    GET_COURSES,
    REGISTER_COURSE,
    DROP_COURSE,
    VIEW_GRADES,
    // Instructor operations
    GET_ASSIGNED_COURSES,
    GET_CLASS_LIST,
    UPDATE_GRADE,
    // Administrator operations
    MANAGE_USER,
    ADD_COURSE,
    UPDATE_COURSE,
    DELETE_COURSE,
    GET_REPORTS,
    CHANGE_PASSWORD,
    // Bonus features: reports, live sessions, audit log, chat, and notifications
    GET_ROLE_REPORT,
    GET_CONNECTED_USERS,
    GET_AUDIT_LOGS,
    GET_CHAT_CONVERSATIONS,
    GET_CHAT_MESSAGES,
    SEND_CHAT_MESSAGE,
    GET_NOTIFICATIONS,
    GET_UNREAD_COUNTS,
    MARK_NOTIFICATION_READ,
    MARK_ALL_NOTIFICATIONS_READ
}
