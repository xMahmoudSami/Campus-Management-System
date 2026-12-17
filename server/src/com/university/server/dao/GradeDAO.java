package com.university.server.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// Handles grade persistence and transactional GRADE_PUBLISHED notifications
public class GradeDAO {
    // Save or update a student's grade and notify the student if grade/remarks changed
    public void save(int enrollmentId, String grade, String remarks) throws SQLException {
        String lookup = "SELECT s.user_id AS student_user_id, c.course_id, c.course_name, "
                + "g.grade AS old_grade, g.remarks AS old_remarks "
                + "FROM Enrollments e "
                + "JOIN Students s ON s.student_id = e.student_id "
                + "JOIN Courses c ON c.course_id = e.course_id "
                + "LEFT JOIN Grades g ON g.enrollment_id = e.enrollment_id "
                + "WHERE e.enrollment_id = ? AND e.status = 'ACTIVE' FOR UPDATE";
        String sql = "INSERT INTO Grades(enrollment_id, grade, remarks) "
                + "SELECT ?, ?, ? FROM Enrollments WHERE enrollment_id = ? AND status = 'ACTIVE' "
                + "ON DUPLICATE KEY UPDATE grade = VALUES(grade), remarks = VALUES(remarks)";
        try (Connection c = DatabaseConnection.open()) {
            c.setAutoCommit(false);
            try {
                int studentUserId;
                int courseId;
                String courseName;
                String oldGrade;
                String oldRemarks;
                try (PreparedStatement info = c.prepareStatement(lookup)) {
                    info.setInt(1, enrollmentId);
                    try (ResultSet r = info.executeQuery()) {
                        if (!r.next()) {
                            throw new SQLException("Active enrollment not found");
                        }
                        studentUserId = r.getInt("student_user_id");
                        courseId = r.getInt("course_id");
                        courseName = Objects.toString(r.getString("course_name"), "Course");
                        oldGrade = Objects.toString(r.getString("old_grade"), "");
                        oldRemarks = Objects.toString(r.getString("old_remarks"), "");
                    }
                }

                try (PreparedStatement p = c.prepareStatement(sql)) {
                    p.setInt(1, enrollmentId);
                    p.setString(2, grade);
                    p.setString(3, remarks);
                    p.setInt(4, enrollmentId);
                    if (p.executeUpdate() == 0) {
                        throw new SQLException("Active enrollment not found");
                    }
                }

                String newGrade = Objects.toString(grade, "").trim();
                String newRemarks = Objects.toString(remarks, "").trim();
                boolean changed = !Objects.equals(oldGrade, newGrade) || !Objects.equals(oldRemarks, newRemarks);
                if (!newGrade.isBlank() && changed) {
                    String desc = "Your grade (" + newGrade + ") for " + courseName + " has been published."
                            + (newRemarks.isBlank() ? "" : " Remarks: " + newRemarks);
                    NotificationDAO.create(
                            c,
                            studentUserId,
                            "GRADE_PUBLISHED",
                            "Grade published: " + courseName,
                            desc,
                            "GRADE",
                            (long) courseId
                    );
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

    // Fetch published grades and schedules for a student
    public List<Map<String, Object>> grades(int studentId) throws SQLException {
        String q = "SELECT e.enrollment_id, e.course_id, e.status, c.course_name, c.schedule, "
                + "iu.full_name instructor_name, e.enrollment_date, g.grade, g.remarks "
                + "FROM Enrollments e "
                + "JOIN Courses c ON c.course_id = e.course_id "
                + "LEFT JOIN Instructors i ON i.instructor_id = c.instructor_id "
                + "LEFT JOIN Users iu ON iu.user_id = i.user_id "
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

    // Fetch university-wide enrollment and capacity summary counts
    public Map<String, Object> reports() throws SQLException {
        String q = "SELECT c.course_id, c.course_name, c.capacity, "
                + "COUNT(CASE WHEN e.status = 'ACTIVE' THEN 1 END) enrolled_count, "
                + "c.capacity - COUNT(CASE WHEN e.status = 'ACTIVE' THEN 1 END) available_seats "
                + "FROM Courses c "
                + "LEFT JOIN Enrollments e ON e.course_id = c.course_id "
                + "GROUP BY c.course_id "
                + "ORDER BY c.course_name";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(q);
             ResultSet r = p.executeQuery()) {
            List<Map<String, Object>> courses = UserDAO.rows(r);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("courses", courses);

            try (PreparedStatement n = c.prepareStatement("SELECT COUNT(*) FROM Users WHERE role = ?")) {
                n.setString(1, "STUDENT");
                try (ResultSet rs = n.executeQuery()) {
                    rs.next();
                    out.put("students", rs.getInt(1));
                }
            }

            try (PreparedStatement n = c.prepareStatement("SELECT COUNT(*) FROM Enrollments WHERE status = ?")) {
                n.setString(1, "ACTIVE");
                try (ResultSet rs = n.executeQuery()) {
                    rs.next();
                    out.put("activeEnrollments", rs.getInt(1));
                }
            }

            return out;
        }
    }
}
