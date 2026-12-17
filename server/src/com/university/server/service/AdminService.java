package com.university.server.service;

import com.university.server.dao.AuditDAO;
import com.university.server.dao.GradeDAO;
import com.university.server.dao.UserDAO;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

// Coordinates administrative user, course, reporting, and audit operations
public class AdminService {
    private final UserDAO users = new UserDAO();
    private final CourseService courses = new CourseService();
    private final GradeDAO grades = new GradeDAO();
    private final AuditDAO audit = new AuditDAO();

    // List all student and instructor accounts
    public List<Map<String, Object>> users() throws SQLException {
        return users.users();
    }

    // Manage a user account without an explicit audit actor
    public void user(String op, Map<String, Object> data) throws SQLException {
        user(null, op, data);
    }

    // Create, update, or delete a user account and record an audit entry
    public void user(Map<String, Object> actor, String op, Map<String, Object> data) throws SQLException {
        users.manage(op, data, actor);
    }

    // Manage a course without an explicit audit actor
    public void course(String op, Map<String, Object> data) throws SQLException {
        course(null, op, data);
    }

    // Create, update, or delete a course and record an audit entry
    public void course(Map<String, Object> actor, String op, Map<String, Object> data) throws SQLException {
        courses.course(op, data, actor);
    }

    // Fetch legacy overview report payload
    public Map<String, Object> reports() throws SQLException {
        return grades.reports();
    }

    // List all instructors for course assignment dropdowns
    public List<Map<String, Object>> instructors() throws SQLException {
        return courses.instructors();
    }

    // Query paginated, filtered administrative audit log events
    public Map<String, Object> auditLogs(Map<String, Object> filters) throws SQLException {
        return audit.query(filters);
    }
}
