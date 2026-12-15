package com.university.server.dao;

// import the Enrollment model here and match DAO methods with model methods
// Create Enrollment.java with the required fields, default constructor, getters, and setters.
// Make sure its fields and method names are compatible with the current EnrollmentDAO implementation.

import java.sql.*;
import java.util.ArrayList;
import java.util.List;


public class EnrollmentDAO {

    // 1. Enrollment Methods

    // Check if a student is already ACTIVELY enrolled in a course
    // (duplicate-prevention check used before REGISTER_COURSE)
    public boolean isAlreadyEnrolled(Connection con, int studentId, int courseId) throws SQLException {
        String sql = "SELECT enrollment_id FROM Enrollments " +
                "WHERE student_id = ? AND course_id = ? AND status = 'ACTIVE'";

        try (PreparedStatement stmt = con.prepareStatement(sql)) {
            stmt.setInt(1, studentId);
            stmt.setInt(2, courseId);

            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    // Find an existing enrollment row for (student_id, course_id), ACTIVE or DROPPED.
    // NOTE: the schema has UNIQUE(student_id, course_id), so a student who dropped
    // a course and wants to register again CANNOT get a second INSERT row —
    // re-registering must UPDATE the existing DROPPED row back to ACTIVE instead.
    public Enrollment findEnrollment(Connection con, int studentId, int courseId) throws SQLException {
        String sql = "SELECT enrollment_id, student_id, course_id, enrollment_date, status " +
                "FROM Enrollments WHERE student_id = ? AND course_id = ?";

        try (PreparedStatement stmt = con.prepareStatement(sql)) {
            stmt.setInt(1, studentId);
            stmt.setInt(2, courseId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapEnrollmentRow(rs);
                }
            }
        }
        return null;
    }

    // Insert a brand new enrollment row (first-time registration for this student+course pair)
    // Takes an existing Connection so the caller (EnrollmentService) can run this
    // inside a transaction together with the capacity check.
    public int insertEnrollment(Connection con, Enrollment enrollment) throws SQLException {
        String sql = "INSERT INTO Enrollments (student_id, course_id, enrollment_date, status) " +
                "VALUES (?, ?, ?, ?)";

        try (PreparedStatement stmt = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setInt(1, enrollment.getStudentId());
            stmt.setInt(2, enrollment.getCourseId());
            stmt.setDate(3, enrollment.getEnrollmentDate());
            stmt.setString(4, enrollment.getStatus());

            stmt.executeUpdate();

            try (ResultSet keys = stmt.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1); // new enrollment_id
                }
            }
        }
        return -1;
    }

    // Re-activate a previously DROPPED enrollment row (re-registration case)
    public boolean reactivateEnrollment(Connection con, int enrollmentId, Date newEnrollmentDate) throws SQLException {
        String sql = "UPDATE Enrollments SET status = 'ACTIVE', enrollment_date = ? WHERE enrollment_id = ?";

        try (PreparedStatement stmt = con.prepareStatement(sql)) {
            stmt.setDate(1, newEnrollmentDate);
            stmt.setInt(2, enrollmentId);

            return stmt.executeUpdate() > 0;
        }
    }

    // Drop a course (mark enrollment as DROPPED instead of deleting the row,
    // so history/grades tied to enrollment_id are preserved)
    public boolean dropEnrollment(Connection con, int studentId, int courseId) throws SQLException {
        String sql = "UPDATE Enrollments SET status = 'DROPPED' " +
                "WHERE student_id = ? AND course_id = ? AND status = 'ACTIVE'";

        try (PreparedStatement stmt = con.prepareStatement(sql)) {
            stmt.setInt(1, studentId);
            stmt.setInt(2, courseId);

            return stmt.executeUpdate() > 0;
        }
    }

    // Get a single enrollment by its ID (used by GradeDAO/UPDATE_GRADE flow)
    public Enrollment getEnrollmentById(int enrollmentId) throws SQLException {
        String sql = "SELECT enrollment_id, student_id, course_id, enrollment_date, status " +
                "FROM Enrollments WHERE enrollment_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, enrollmentId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapEnrollmentRow(rs);
                }
            }
        }
        return null;
    }

    // Get all ACTIVE enrollments (with course info) for a given student (VIEW_GRADES / My Courses)
    public List<Enrollment> getActiveEnrollmentsByStudentId(int studentId) throws SQLException {
        String sql = "SELECT enrollment_id, student_id, course_id, enrollment_date, status " +
                "FROM Enrollments WHERE student_id = ? AND status = 'ACTIVE'";
        List<Enrollment> enrollments = new ArrayList<>();

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, studentId);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    enrollments.add(mapEnrollmentRow(rs));
                }
            }
        }
        return enrollments;
    }

    // Get the class list: all ACTIVE enrollments for a given course (GET_CLASS_LIST)
    public List<Enrollment> getActiveEnrollmentsByCourseId(int courseId) throws SQLException {
        String sql = "SELECT enrollment_id, student_id, course_id, enrollment_date, status " +
                "FROM Enrollments WHERE course_id = ? AND status = 'ACTIVE'";
        List<Enrollment> enrollments = new ArrayList<>();

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, courseId);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    enrollments.add(mapEnrollmentRow(rs));
                }
            }
        }
        return enrollments;
    }


    // 2. Capacity Methods (used inside the synchronized/transactional registration flow)

    // Count current ACTIVE enrollments for a course. Takes an existing Connection
    // so the count and the insert happen inside the SAME transaction
    // (see EnrollmentService for the synchronized critical section).
    public int countActiveEnrollments(Connection con, int courseId) throws SQLException {
        String sql = "SELECT COUNT(*) AS enrolled_count FROM Enrollments " +
                "WHERE course_id = ? AND status = 'ACTIVE'";

        try (PreparedStatement stmt = con.prepareStatement(sql)) {
            stmt.setInt(1, courseId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("enrolled_count");
                }
            }
        }
        return 0;
    }


    // Row mappers ( transfer the database from result set to object )

    private Enrollment mapEnrollmentRow(ResultSet rs) throws SQLException {
        Enrollment enrollment = new Enrollment();
        enrollment.setEnrollmentId(rs.getInt("enrollment_id"));
        enrollment.setStudentId(rs.getInt("student_id"));
        enrollment.setCourseId(rs.getInt("course_id"));
        enrollment.setEnrollmentDate(rs.getDate("enrollment_date"));
        enrollment.setStatus(rs.getString("status"));
        return enrollment;
    }
}