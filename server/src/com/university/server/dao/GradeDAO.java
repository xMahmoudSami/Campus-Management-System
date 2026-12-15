package com.university.server.dao;

// import the Grade model here and match DAO methods with model methods
// Create Grade.java with the required fields, default constructor, getters, and setters.
// Make sure its fields and method names are compatible with the current GradeDAO implementation.

import java.sql.*;
import java.util.ArrayList;
import java.util.List;


public class GradeDAO {

    // 1. Grade Methods

    // Check if a grade already exists for a given enrollment
    // (used to decide INSERT vs UPDATE in UPDATE_GRADE flow)
    public boolean gradeExists(Connection con, int enrollmentId) throws SQLException {
        String sql = "SELECT grade_id FROM Grades WHERE enrollment_id = ?";

        try (PreparedStatement stmt = con.prepareStatement(sql)) {
            stmt.setInt(1, enrollmentId);

            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    // Insert a new grade for an enrollment (first-time grading)
    // Takes an existing Connection so the caller (CourseService) can run this
    // inside the same transaction as the enrollment/course validation checks.
    public int insertGrade(Connection con, Grade grade) throws SQLException {
        String sql = "INSERT INTO Grades (enrollment_id, grade, remarks) VALUES (?, ?, ?)";

        try (PreparedStatement stmt = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setInt(1, grade.getEnrollmentId());
            stmt.setString(2, grade.getGrade());
            stmt.setString(3, grade.getRemarks());

            stmt.executeUpdate();

            try (ResultSet keys = stmt.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1); // new grade_id
                }
            }
        }
        return -1;
    }

    // Update an existing grade (instructor revises a previously entered grade)
    public boolean updateGrade(Connection con, Grade grade) throws SQLException {
        String sql = "UPDATE Grades SET grade = ?, remarks = ? WHERE enrollment_id = ?";

        try (PreparedStatement stmt = con.prepareStatement(sql)) {
            stmt.setString(1, grade.getGrade());
            stmt.setString(2, grade.getRemarks());
            stmt.setInt(3, grade.getEnrollmentId());

            return stmt.executeUpdate() > 0;
        }
    }

    // Insert-or-update in one call: lets EnrollmentService/CourseService call a single
    // method for UPDATE_GRADE without checking gradeExists() itself first.
    public boolean upsertGrade(Connection con, Grade grade) throws SQLException {
        if (gradeExists(con, grade.getEnrollmentId())) {
            return updateGrade(con, grade);
        } else {
            return insertGrade(con, grade) != -1;
        }
    }

    // Get the grade for a single enrollment (used by VIEW_GRADES / class list)
    public Grade getGradeByEnrollmentId(int enrollmentId) throws SQLException {
        String sql = "SELECT grade_id, enrollment_id, grade, remarks FROM Grades WHERE enrollment_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, enrollmentId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapGradeRow(rs);
                }
            }
        }
        return null;
    }

    // Get all grades for a student, joined with Enrollments to know which course each grade belongs to
    // (VIEW_GRADES: student sees enrolled courses + grades + remarks)
    public List<Grade> getGradesByStudentId(int studentId) throws SQLException {
        String sql = "SELECT g.grade_id, g.enrollment_id, g.grade, g.remarks " +
                "FROM Grades g JOIN Enrollments e ON g.enrollment_id = e.enrollment_id " +
                "WHERE e.student_id = ?";
        List<Grade> grades = new ArrayList<>();

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, studentId);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    grades.add(mapGradeRow(rs));
                }
            }
        }
        return grades;
    }

    // Get all grades for a course, joined with Enrollments
    // (instructor viewing/grading the full class list)
    public List<Grade> getGradesByCourseId(int courseId) throws SQLException {
        String sql = "SELECT g.grade_id, g.enrollment_id, g.grade, g.remarks " +
                "FROM Grades g JOIN Enrollments e ON g.enrollment_id = e.enrollment_id " +
                "WHERE e.course_id = ?";
        List<Grade> grades = new ArrayList<>();

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, courseId);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    grades.add(mapGradeRow(rs));
                }
            }
        }
        return grades;
    }

    // Delete a grade record (rarely used, e.g. Admin correcting a mistaken entry)
    public boolean deleteGrade(int gradeId) throws SQLException {
        String sql = "DELETE FROM Grades WHERE grade_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, gradeId);
            return stmt.executeUpdate() > 0;
        }
    }


    // Row mappers ( transfer the database from result set to object )

    private Grade mapGradeRow(ResultSet rs) throws SQLException {
        Grade grade = new Grade();
        grade.setGradeId(rs.getInt("grade_id"));
        grade.setEnrollmentId(rs.getInt("enrollment_id"));
        grade.setGrade(rs.getString("grade"));
        grade.setRemarks(rs.getString("remarks"));
        return grade;
    }
}