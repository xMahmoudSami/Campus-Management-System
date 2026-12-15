package com.university.server.dao;

// import the Course model here and match DAO methods with model methods
// Create Course.java with the required fields, default constructor, getters, and setters.
// Make sure its fields and method names are compatible with the current CourseDAO implementation.

import java.sql.*;
import java.util.ArrayList;
import java.util.List;


public class CourseDAO {

    // 1. Course Methods

    // insert or add course
    public int insertCourse(Course course) throws SQLException {
        String sql = "INSERT INTO Courses (course_name, description, capacity, instructor_id) " +
                "VALUES (?, ?, ?, ?)";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            stmt.setString(1, course.getCourseName());
            stmt.setString(2, course.getDescription());
            stmt.setInt(3, course.getCapacity());
            stmt.setInt(4, course.getInstructorId());

            stmt.executeUpdate();

            try (ResultSet keys = stmt.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1); // new course_id
                }
            }
        }
        return -1;
    }

    // Display the course by ID
    public Course getCourseById(int courseId) throws SQLException {
        String sql = "SELECT course_id, course_name, description, capacity, instructor_id " +
                "FROM Courses WHERE course_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, courseId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapCourseRow(rs);
                }
            }
        }
        return null;
    }

    // Show all courses (catalog view, students/admin)
    public List<Course> getAllCourses() throws SQLException {
        String sql = "SELECT course_id, course_name, description, capacity, instructor_id FROM Courses";
        List<Course> courses = new ArrayList<>();

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                courses.add(mapCourseRow(rs));
            }
        }
        return courses;
    }

    // Search/filter courses by keyword (course name) or department
    public List<Course> searchCourses(String keyword, String department) throws SQLException {
        StringBuilder sql = new StringBuilder(
                "SELECT c.course_id, c.course_name, c.description, c.capacity, c.instructor_id " +
                        "FROM Courses c JOIN Instructors i ON c.instructor_id = i.instructor_id WHERE 1=1");

        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND c.course_name LIKE ?");
        }
        if (department != null && !department.isBlank()) {
            sql.append(" AND i.department = ?");
        }

        List<Course> courses = new ArrayList<>();

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql.toString())) {

            int index = 1;
            if (keyword != null && !keyword.isBlank()) {
                stmt.setString(index++, "%" + keyword + "%");
            }
            if (department != null && !department.isBlank()) {
                stmt.setString(index++, department);
            }

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    courses.add(mapCourseRow(rs));
                }
            }
        }
        return courses;
    }

    // Get all courses assigned to a specific instructor
    public List<Course> getCoursesByInstructorId(int instructorId) throws SQLException {
        String sql = "SELECT course_id, course_name, description, capacity, instructor_id " +
                "FROM Courses WHERE instructor_id = ?";
        List<Course> courses = new ArrayList<>();

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, instructorId);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    courses.add(mapCourseRow(rs));
                }
            }
        }
        return courses;
    }

    // update course information (name, description, capacity, assigned instructor)
    public boolean updateCourse(Course course) throws SQLException {
        String sql = "UPDATE Courses SET course_name = ?, description = ?, capacity = ?, instructor_id = ? " +
                "WHERE course_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setString(1, course.getCourseName());
            stmt.setString(2, course.getDescription());
            stmt.setInt(3, course.getCapacity());
            stmt.setInt(4, course.getInstructorId());
            stmt.setInt(5, course.getCourseId());

            return stmt.executeUpdate() > 0;
        }
    }

    // assign/reassign an instructor to a course
    public boolean assignInstructor(int courseId, int instructorId) throws SQLException {
        String sql = "UPDATE Courses SET instructor_id = ? WHERE course_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, instructorId);
            stmt.setInt(2, courseId);

            return stmt.executeUpdate() > 0;
        }
    }

    // Delete course also delete from other tables cause FOREIGN KEY is have ON DELETE CASCADE in (schema.sql)
    public boolean deleteCourse(int courseId) throws SQLException {
        String sql = "DELETE FROM Courses WHERE course_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, courseId);
            return stmt.executeUpdate() > 0;
        }
    }


    // 2. Capacity Methods

    // Get the current enrolled count for a course (used before REGISTER_COURSE)
    public int getEnrolledCount(int courseId) throws SQLException {
        String sql = "SELECT COUNT(*) AS enrolled_count FROM Enrollments " +
                "WHERE course_id = ? AND status = 'ACTIVE'";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, courseId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("enrolled_count");
                }
            }
        }
        return 0;
    }

    // Check if a course still has available seats (enrolled < capacity)
    public boolean hasAvailableSeat(int courseId) throws SQLException {
        Course course = getCourseById(courseId);
        if (course == null) {
            return false;
        }
        int enrolled = getEnrolledCount(courseId);
        return enrolled < course.getCapacity();
    }


    // Row mappers ( transfer the database from result set to object )

    private Course mapCourseRow(ResultSet rs) throws SQLException {
        Course course = new Course();
        course.setCourseId(rs.getInt("course_id"));
        course.setCourseName(rs.getString("course_name"));
        course.setDescription(rs.getString("description"));
        course.setCapacity(rs.getInt("capacity"));
        course.setInstructorId(rs.getInt("instructor_id"));
        return course;
    }
}