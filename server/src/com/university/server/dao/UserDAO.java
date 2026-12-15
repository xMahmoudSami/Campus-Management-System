package com.university.server.dao;

// import the 3 models here and match DAO methods with models methods
// Create User.java, Student.java, and Instructor.java with the required fields, default constructors, getters, and setters.
// Make sure their fields and method names are compatible with the current UserDAO implementation.

import java.sql.*;
import java.util.ArrayList;
import java.util.List;


public class UserDAO {

    // we use in methods try with resources so we don't have to write close() method

    // 1. User Methods

    public int insertUser(User user) throws SQLException {
        String sql = "INSERT INTO Users (username, password_hash, full_name, email, role) " +
                "VALUES (?, ?, ?, ?, ?)";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            stmt.setString(1, user.getUsername());
            stmt.setString(2, user.getPasswordHash());
            stmt.setString(3, user.getFullName());
            stmt.setString(4, user.getEmail());
            stmt.setString(5, user.getRole());

            stmt.executeUpdate();

            try (ResultSet keys = stmt.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1); // new user_id
                }
            }
        }
        return -1;
    }

    // Display the user by ID
    public User getUserById(int userId) throws SQLException {
        String sql = "SELECT user_id, username, password_hash, full_name, email, role " +
                "FROM Users WHERE user_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, userId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapUserRow(rs);
                }
            }
        }
        return null;
    }

    //Display the user by username
    public User getUserByUsername(String username) throws SQLException {
        String sql = "SELECT user_id, username, password_hash, full_name, email, role " +
                "FROM Users WHERE username = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setString(1, username);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapUserRow(rs);
                }
            }
        }
        return null; // not found
    }

    // Show all users (Admin dashboard only)
    public List<User> getAllUsers() throws SQLException {
        String sql = "SELECT user_id, username, password_hash, full_name, email, role FROM Users";
        List<User> users = new ArrayList<>();

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                users.add(mapUserRow(rs));
            }
        }
        return users;
    }

    // update user information
    public boolean updateUser(User user) throws SQLException {
        String sql = "UPDATE Users SET full_name = ?, email = ? WHERE user_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setString(1, user.getFullName());
            stmt.setString(2, user.getEmail());
            stmt.setInt(3, user.getUserId());

            return stmt.executeUpdate() > 0;
        }
    }

    // Delete user also delete from other tables cause FOREIGN KEY is have ON DELETE CASCADE in (schema.sql)
    public boolean deleteUser(int userId) throws SQLException {
        String sql = "DELETE FROM Users WHERE user_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, userId);
            return stmt.executeUpdate() > 0;
        }
    }


    // 2. Student Methods

    // Insert or add student
    public int insertStudent(Student student) throws SQLException {
        String sql = "INSERT INTO Students (user_id, department, academic_year) VALUES (?, ?, ?)";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            stmt.setInt(1, student.getUserId());
            stmt.setString(2, student.getDepartment());
            stmt.setInt(3, student.getAcademicYear());

            stmt.executeUpdate();

            try (ResultSet keys = stmt.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1); // new student_id
                }
            }
        }
        return -1;
    }

    // Display Student information by user ID (JOIN with Users table)
    public Student getStudentByUserId(int userId) throws SQLException {
        String sql = "SELECT s.student_id, s.user_id, s.department, s.academic_year, " +
                "u.username, u.full_name, u.email " +
                "FROM Students s JOIN Users u ON s.user_id = u.user_id " +
                "WHERE s.user_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, userId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapStudentRow(rs);
                }
            }
        }
        return null;
    }

    // UPDATE student information
    public boolean updateStudent(Student student) throws SQLException {
        String sql = "UPDATE Students SET department = ?, academic_year = ? WHERE student_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setString(1, student.getDepartment());
            stmt.setInt(2, student.getAcademicYear());
            stmt.setInt(3, student.getStudentId());

            return stmt.executeUpdate() > 0;
        }
    }

    // DELETE student
    public boolean deleteStudent(int studentId) throws SQLException {
        String sql = "DELETE FROM Students WHERE student_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, studentId);
            return stmt.executeUpdate() > 0;
        }
    }


    // 3. Instructor Methods


    // insert or add instructor
    public int insertInstructor(Instructor instructor) throws SQLException {
        String sql = "INSERT INTO Instructors (user_id, department) VALUES (?, ?)";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            stmt.setInt(1, instructor.getUserId());
            stmt.setString(2, instructor.getDepartment());

            stmt.executeUpdate();

            try (ResultSet keys = stmt.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1); // new instructor_id
                }
            }
        }
        return -1;
    }

    // Display Instructor information by user ID (JOIN users table )
    public Instructor getInstructorByUserId(int userId) throws SQLException {
        String sql = "SELECT i.instructor_id, i.user_id, i.department, " +
                "u.username, u.full_name, u.email " +
                "FROM Instructors i JOIN Users u ON i.user_id = u.user_id " +
                "WHERE i.user_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, userId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapInstructorRow(rs);
                }
            }
        }
        return null;
    }

    // update instructor information
    public boolean updateInstructor(Instructor instructor) throws SQLException {
        String sql = "UPDATE Instructors SET department = ? WHERE instructor_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setString(1, instructor.getDepartment());
            stmt.setInt(2, instructor.getInstructorId());

            return stmt.executeUpdate() > 0;
        }
    }

    // delete instructor
    public boolean deleteInstructor(int instructorId) throws SQLException {
        String sql = "DELETE FROM Instructors WHERE instructor_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement stmt = con.prepareStatement(sql)) {

            stmt.setInt(1, instructorId);
            return stmt.executeUpdate() > 0;
        }
    }


    // Row mappers ( transfer the database from result set to object )

    private User mapUserRow(ResultSet rs) throws SQLException {
        User user = new User();
        user.setUserId(rs.getInt("user_id"));
        user.setUsername(rs.getString("username"));
        user.setPasswordHash(rs.getString("password_hash"));
        user.setFullName(rs.getString("full_name"));
        user.setEmail(rs.getString("email"));
        user.setRole(rs.getString("role"));
        return user;
    }

    private Student mapStudentRow(ResultSet rs) throws SQLException {
        Student student = new Student();
        student.setStudentId(rs.getInt("student_id"));
        student.setUserId(rs.getInt("user_id"));
        student.setDepartment(rs.getString("department"));
        student.setAcademicYear(rs.getInt("academic_year"));
        student.setUsername(rs.getString("username"));
        student.setFullName(rs.getString("full_name"));
        student.setEmail(rs.getString("email"));
        return student;
    }

    private Instructor mapInstructorRow(ResultSet rs) throws SQLException {
        Instructor instructor = new Instructor();
        instructor.setInstructorId(rs.getInt("instructor_id"));
        instructor.setUserId(rs.getInt("user_id"));
        instructor.setDepartment(rs.getString("department"));
        instructor.setUsername(rs.getString("username"));
        instructor.setFullName(rs.getString("full_name"));
        instructor.setEmail(rs.getString("email"));
        return instructor;
    }
}