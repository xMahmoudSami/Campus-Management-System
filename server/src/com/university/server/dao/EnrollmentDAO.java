package com.university.server.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

// Manages student course registrations, drops, and roster queries
public class EnrollmentDAO {
    // Register a student in a course inside a capacity-locked transaction
    public synchronized void register(int studentId, int courseId) throws SQLException {
        try (Connection c = DatabaseConnection.open()) {
            c.setAutoCommit(false);
            try {
                int cap;
                try (PreparedStatement p = c.prepareStatement("SELECT capacity FROM Courses WHERE course_id = ? FOR UPDATE")) {
                    p.setInt(1, courseId);
                    try (ResultSet r = p.executeQuery()) {
                        if (!r.next()) {
                            throw new SQLException("Course not found");
                        }
                        cap = r.getInt(1);
                    }
                }

                try (PreparedStatement p = c.prepareStatement("SELECT status FROM Enrollments WHERE student_id = ? AND course_id = ?")) {
                    p.setInt(1, studentId);
                    p.setInt(2, courseId);
                    try (ResultSet r = p.executeQuery()) {
                        if (r.next() && "ACTIVE".equals(r.getString(1))) {
                            throw new SQLException("You are already registered for this course");
                        }
                    }
                }

                int count;
                try (PreparedStatement p = c.prepareStatement("SELECT COUNT(*) FROM Enrollments WHERE course_id = ? AND status = 'ACTIVE'")) {
                    p.setInt(1, courseId);
                    try (ResultSet r = p.executeQuery()) {
                        r.next();
                        count = r.getInt(1);
                    }
                }

                if (count >= cap) {
                    throw new SQLException("Course is full");
                }

                String upsert = "INSERT INTO Enrollments(student_id, course_id, enrollment_date, status) "
                        + "VALUES(?, ?, CURRENT_DATE, 'ACTIVE') "
                        + "ON DUPLICATE KEY UPDATE enrollment_date = CURRENT_DATE, status = 'ACTIVE'";
                try (PreparedStatement p = c.prepareStatement(upsert)) {
                    p.setInt(1, studentId);
                    p.setInt(2, courseId);
                    p.executeUpdate();
                }

                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            } catch (RuntimeException e) {
                c.rollback();
                throw new SQLException(e);
            }
        }
    }

    // Mark an active enrollment as DROPPED
    public synchronized void drop(int studentId, int courseId) throws SQLException {
        String sql = "UPDATE Enrollments SET status = 'DROPPED' WHERE student_id = ? AND course_id = ? AND status = 'ACTIVE'";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, studentId);
            p.setInt(2, courseId);
            if (p.executeUpdate() == 0) {
                throw new SQLException("Active enrollment not found");
            }
        }
    }

    // Fetch active courses and grades for a student
    public List<Map<String, Object>> myCourses(int studentId) throws SQLException {
        String q = "SELECT e.enrollment_id, e.student_id, e.course_id, e.enrollment_date, e.status, "
                + "c.course_name, c.description, c.capacity, u.full_name instructor_name, g.grade, g.remarks "
                + "FROM Enrollments e "
                + "JOIN Courses c ON c.course_id = e.course_id "
                + "LEFT JOIN Instructors i ON i.instructor_id = c.instructor_id "
                + "LEFT JOIN Users u ON u.user_id = i.user_id "
                + "LEFT JOIN Grades g ON g.enrollment_id = e.enrollment_id "
                + "WHERE e.student_id = ? AND e.status = 'ACTIVE' "
                + "ORDER BY c.course_name";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(q)) {
            p.setInt(1, studentId);
            try (ResultSet r = p.executeQuery()) {
                return UserDAO.rows(r);
            }
        }
    }

    // Fetch active enrolled students and grades for a course
    public List<Map<String, Object>> classList(int courseId) throws SQLException {
        String q = "SELECT e.enrollment_id, e.student_id, u.full_name, u.email, s.department, "
                + "s.academic_year, g.grade, g.remarks "
                + "FROM Enrollments e "
                + "JOIN Students s ON s.student_id = e.student_id "
                + "JOIN Users u ON u.user_id = s.user_id "
                + "LEFT JOIN Grades g ON g.enrollment_id = e.enrollment_id "
                + "WHERE e.course_id = ? AND e.status = 'ACTIVE' "
                + "ORDER BY u.full_name";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(q)) {
            p.setInt(1, courseId);
            try (ResultSet r = p.executeQuery()) {
                return UserDAO.rows(r);
            }
        }
    }
}
