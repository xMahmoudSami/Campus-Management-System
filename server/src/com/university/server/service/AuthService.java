package com.university.server.service;

// Import Models and UserDAO
import com.university.server.dao.UserDAO;

import java.sql.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;


public class AuthService {

    // Create DAO object to communicate with the database
    private final UserDAO userDAO = new UserDAO();

    // Store active user sessions in server memory (RAM)
    private final Map<Integer, User> activeSessions = new ConcurrentHashMap<>();


    // 1. Login Method

    // Validate login credentials and start a user session
    public User login(String username, String password) throws SQLException {

        // Check if username or password is empty
        if (username == null || username.trim().isEmpty() ||
                password == null || password.trim().isEmpty()) {
            return null;
        }

        // Get user from database using username
        User user = userDAO.getUserByUsername(username.trim());

        // Check if user exists and password matches
        if (user == null || user.getPasswordHash() == null ||
                !user.getPasswordHash().equals(password)) {
            return null;
        }

        // Verify user role
        if (!checkRole(user.getRole())) {
            return null;
        }

        // Start user session
        activeSessions.put(user.getUserId(), user);

        return user;
    }


    // 2. Register Method

    // Create a new user account (and the related Student / Instructor row)
    // Returns the new user_id, or -1 if registration failed
    public int register(User user) throws SQLException {

        // Check if user object is null
        if (user == null) {
            return -1;
        }

        // Validate required fields
        if (user.getUsername() == null || user.getUsername().trim().isEmpty() ||
                user.getPasswordHash() == null || user.getPasswordHash().trim().isEmpty() ||
                user.getFullName() == null || user.getFullName().trim().isEmpty() ||
                user.getEmail() == null || user.getEmail().trim().isEmpty() ||
                user.getRole() == null || user.getRole().trim().isEmpty()) {
            return -1;
        }

        // Verify user role
        if (!checkRole(user.getRole())) {
            return -1;
        }

        // Clean the data before saving
        user.setUsername(user.getUsername().trim());
        user.setRole(user.getRole().trim().toUpperCase());

        // Check if username already exists
        if (checkUsername(user.getUsername())) {
            return -1;
        }

        // 1. Insert into Users table
        int userId = userDAO.insertUser(user);

        if (userId == -1) {
            return -1;
        }

        // 2. Insert into the related table based on role
        if (user.getRole().equals("STUDENT")) {

            Student student = new Student();
            student.setUserId(userId);
            student.setDepartment("General");   // default value
            student.setAcademicYear(1);         // default value

            if (userDAO.insertStudent(student) == -1) {
                return -1;
            }

        } else if (user.getRole().equals("INSTRUCTOR")) {

            Instructor instructor = new Instructor();
            instructor.setUserId(userId);
            instructor.setDepartment("General"); // default value

            if (userDAO.insertInstructor(instructor) == -1) {
                return -1;
            }
        }
        // ADMIN: stored only in Users table, nothing else to insert

        return userId;
    }


    // 3. Check Username Method

    // Check if username is already registered
    public boolean checkUsername(String username) throws SQLException {

        if (username == null || username.trim().isEmpty()) {
            return false;
        }

        // Search for username in database
        User user = userDAO.getUserByUsername(username.trim());

        return user != null;
    }


    // 4. Check Role Method

    // Verify that the role is one of the supported roles
    public boolean checkRole(String role) {

        if (role == null) {
            return false;
        }

        return role.equalsIgnoreCase("STUDENT") ||
                role.equalsIgnoreCase("INSTRUCTOR") ||
                role.equalsIgnoreCase("ADMIN");
    }


    // 5. Logout Method

    // End an active user session
    public boolean logout(int userId) {

        return activeSessions.remove(userId) != null;
    }


    // 6. Check Active Session Method

    // Check if the user currently has an active session
    public boolean isUserActive(int userId) {

        return activeSessions.containsKey(userId);
    }


    // 7. Get Active User Method

    // Get user information from the active session
    public User getActiveUser(int userId) {

        return activeSessions.get(userId);
    }
}