package com.university.server.service;

import com.university.server.dao.CourseDAO;
import com.university.server.dao.EnrollmentDAO;
import com.university.server.dao.GradeDAO;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

// Service layer for course catalog queries, rosters, and grade publishing
public class CourseService {
    private final CourseDAO dao = new CourseDAO();
    private final EnrollmentDAO enroll = new EnrollmentDAO();
    private final GradeDAO grades = new GradeDAO();

    // Search/list courses with optional keyword and department filters
    public List<Map<String, Object>> courses(String keyword, String dept) throws SQLException {
        return dao.all(keyword, dept);
    }

    // List courses assigned to an instructor
    public List<Map<String, Object>> assigned(int instructorId) throws SQLException {
        return dao.assigned(instructorId);
    }

    // List active students enrolled in a course
    public List<Map<String, Object>> classList(int courseId) throws SQLException {
        return enroll.classList(courseId);
    }

    // Validate and publish a student's grade and remarks
    public void grade(int enrollmentId, String grade, String remarks) throws SQLException {
        if (grade == null || grade.isBlank() || grade.length() > 5) {
            throw new SQLException("Grade must contain 1–5 characters");
        }
        if (remarks != null && remarks.length() > 255) {
            throw new SQLException("Remarks must be 255 characters or fewer");
        }
        grades.save(enrollmentId, grade.trim(), remarks == null ? "" : remarks.trim());
    }

    // List all instructors
    public List<Map<String, Object>> instructors() throws SQLException {
        return dao.instructors();
    }

    // Create, update, or delete a course
    public void course(String op, Map<String, Object> data) throws SQLException {
        course(op, data, null);
    }

    public void course(String op, Map<String, Object> data, Map<String, Object> actor) throws SQLException {
        dao.save(op, data, actor);
    }
}
