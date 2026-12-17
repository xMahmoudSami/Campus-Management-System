package com.university.server.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class UserDAO {
    public Map<String, Object> authenticate(String username, String password) throws SQLException {
        String q = "SELECT u.user_id, u.username, u.password_hash, u.full_name, u.email, u.role, "
                + "s.student_id, s.department AS student_department, s.academic_year, "
                + "i.instructor_id, i.department AS instructor_department "
                + "FROM Users u "
                + "LEFT JOIN Students s ON s.user_id = u.user_id "
                + "LEFT JOIN Instructors i ON i.user_id = u.user_id "
                + "WHERE u.username = ?";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(q)) {
            p.setString(1, username);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    return null;
                }
                String hash = r.getString("password_hash");
                if (!PasswordHasher.verify(password, hash)) {
                    return null;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                for (String k : List.of(
                        "user_id", "username", "full_name", "email", "role",
                        "student_id", "student_department", "academic_year",
                        "instructor_id", "instructor_department")) {
                    Object v = r.getObject(k);
                    if (v != null) {
                        m.put(k, v);
                    }
                }
                return m;
            }
        }
    }

    public Map<String, Object> profile(int uid) throws SQLException {
        String q = "SELECT u.user_id, u.username, u.full_name, u.email, u.role, "
                + "s.student_id, s.department, s.academic_year "
                + "FROM Users u LEFT JOIN Students s ON s.user_id = u.user_id WHERE u.user_id = ?";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(q)) {
            p.setInt(1, uid);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? row(r) : null;
            }
        }
    }

    public boolean updateProfile(int uid, String name, String email, String department, Integer year) throws SQLException {
        if (name == null || name.isBlank() || email == null || !email.contains("@")
                || department == null || department.isBlank() || year == null || year < 1) {
            throw new SQLException("Enter a name, valid email, department, and positive academic year");
        }
        try (Connection c = DatabaseConnection.open()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement p = c.prepareStatement("UPDATE Users SET full_name = ?, email = ? WHERE user_id = ?")) {
                    p.setString(1, name.trim());
                    p.setString(2, email.trim());
                    p.setInt(3, uid);
                    p.executeUpdate();
                }
                try (PreparedStatement p = c.prepareStatement("UPDATE Students SET department = ?, academic_year = ? WHERE user_id = ?")) {
                    p.setString(1, department.trim());
                    p.setInt(2, year);
                    p.setInt(3, uid);
                    p.executeUpdate();
                }
                c.commit();
                return true;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public void updatePassword(int userId, String username, String newPassword) throws SQLException {
        if (userId < 1 || username == null || username.isBlank()) {
            throw new SQLException("Authenticated account identity is required");
        }
        if (newPassword == null || newPassword.length() < 8) {
            throw new SQLException("Choose a password of at least eight characters");
        }
        try {
            PasswordHasher.validateForHashing(newPassword);
        } catch (IllegalArgumentException e) {
            throw new SQLException(e.getMessage(), e);
        }
        String hashed = PasswordHasher.hash(newPassword);
        try (Connection c = DatabaseConnection.open()) {
            c.setAutoCommit(false);
            try (PreparedStatement p = c.prepareStatement(
                    "UPDATE Users SET password_hash = ? WHERE user_id = ? AND username = ?")) {
                p.setString(1, hashed);
                p.setInt(2, userId);
                p.setString(3, username);
                if (p.executeUpdate() != 1) {
                    throw new SQLException("Account not found");
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public List<Map<String, Object>> users() throws SQLException {
        String q = "SELECT u.user_id, u.username, u.full_name, u.email, u.role, "
                + "COALESCE(s.department, i.department) department, s.academic_year "
                + "FROM Users u "
                + "LEFT JOIN Students s ON s.user_id = u.user_id "
                + "LEFT JOIN Instructors i ON i.user_id = u.user_id "
                + "WHERE u.role IN ('STUDENT', 'INSTRUCTOR') "
                + "ORDER BY u.user_id";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(q);
             ResultSet r = p.executeQuery()) {
            return rows(r);
        }
    }

    public void manage(String operation, Map<String, Object> d) throws SQLException {
        String role = str(d, "role").toUpperCase(Locale.ROOT);
        if (!Set.of("STUDENT", "INSTRUCTOR").contains(role)) {
            throw new SQLException("Only student and instructor accounts can be managed");
        }
        if (!Set.of("ADD", "EDIT", "DELETE").contains(operation)) {
            throw new SQLException("Unsupported user operation");
        }
        String rawPassword = rawStr(d, "password");
        if ("ADD".equals(operation)) {
            if (str(d, "username").isBlank()
                    || str(d, "fullName").isBlank()
                    || !str(d, "email").contains("@")
                    || str(d, "department").isBlank()
                    || ("STUDENT".equals(role) && num(d, "academicYear", 1) < 1)) {
                throw new SQLException("Complete the account fields, enter a valid email, and use a positive year");
            }
            if (rawPassword.length() < 8) {
                throw new SQLException("Choose a password of at least eight characters");
            }
            try {
                PasswordHasher.validateForHashing(rawPassword);
            } catch (IllegalArgumentException e) {
                throw new SQLException(e.getMessage(), e);
            }
        }
        if ("EDIT".equals(operation) && (num(d, "userId", 0) < 1
                || str(d, "fullName").isBlank()
                || !str(d, "email").contains("@")
                || str(d, "department").isBlank()
                || ("STUDENT".equals(role) && num(d, "academicYear", 1) < 1))) {
            throw new SQLException("Enter a valid name, email, department, and academic year");
        }
        if ("DELETE".equals(operation) && num(d, "userId", 0) < 1) {
            throw new SQLException("Choose a valid account");
        }

        try (Connection c = DatabaseConnection.open()) {
            c.setAutoCommit(false);
            try {
                int id = num(d, "userId", 0);
                switch (operation) {
                    case "DELETE" -> {
                        try (PreparedStatement p = c.prepareStatement("DELETE FROM Users WHERE user_id = ? AND role IN ('STUDENT', 'INSTRUCTOR')")) {
                            p.setInt(1, id);
                            if (p.executeUpdate() == 0) {
                                throw new SQLException("Account not found");
                            }
                        }
                    }
                    case "ADD" -> {
                        String q = "INSERT INTO Users(username, password_hash, full_name, email, role) VALUES(?, ?, ?, ?, ?)";
                        int uid;
                        try (PreparedStatement p = c.prepareStatement(q, Statement.RETURN_GENERATED_KEYS)) {
                            p.setString(1, str(d, "username"));
                            p.setString(2, PasswordHasher.hash(rawPassword));
                            p.setString(3, str(d, "fullName"));
                            p.setString(4, str(d, "email"));
                            p.setString(5, role);
                            p.executeUpdate();
                            try (ResultSet g = p.getGeneratedKeys()) {
                                g.next();
                                uid = g.getInt(1);
                            }
                        }
                        if ("STUDENT".equals(role)) {
                            try (PreparedStatement p = c.prepareStatement("INSERT INTO Students(user_id, department, academic_year) VALUES(?, ?, ?)")) {
                                p.setInt(1, uid);
                                p.setString(2, str(d, "department"));
                                p.setInt(3, num(d, "academicYear", 1));
                                p.executeUpdate();
                            }
                        } else {
                            try (PreparedStatement p = c.prepareStatement("INSERT INTO Instructors(user_id, department) VALUES(?, ?)")) {
                                p.setInt(1, uid);
                                p.setString(2, str(d, "department"));
                                p.executeUpdate();
                            }
                        }
                    }
                    default -> {
                        try (PreparedStatement p = c.prepareStatement("UPDATE Users SET full_name = ?, email = ? WHERE user_id = ? AND role IN ('STUDENT', 'INSTRUCTOR')")) {
                            p.setString(1, str(d, "fullName"));
                            p.setString(2, str(d, "email"));
                            p.setInt(3, id);
                            p.executeUpdate();
                        }
                        String sql = "STUDENT".equals(role)
                                ? "UPDATE Students SET department = ?, academic_year = ? WHERE user_id = ?"
                                : "UPDATE Instructors SET department = ? WHERE user_id = ?";
                        try (PreparedStatement p = c.prepareStatement(sql)) {
                            p.setString(1, str(d, "department"));
                            if ("STUDENT".equals(role)) {
                                p.setInt(2, num(d, "academicYear", 1));
                                p.setInt(3, id);
                            } else {
                                p.setInt(2, id);
                            }
                            p.executeUpdate();
                        }
                    }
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

    static String str(Map<String, Object> m, String k) {
        return Objects.toString(m.get(k), "").trim();
    }

    static String rawStr(Map<String, Object> m, String k) {
        return Objects.toString(m.get(k), "");
    }

    static int num(Map<String, Object> m, String k, int d) {
        Object x = m.get(k);
        return x == null ? d : Integer.parseInt(x.toString());
    }

    static Map<String, Object> row(ResultSet r) throws SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        ResultSetMetaData md = r.getMetaData();
        for (int i = 1; i <= md.getColumnCount(); i++) {
            Object v = r.getObject(i);
            if (v instanceof Date d) {
                v = d.toString();
            }
            if (v != null) {
                m.put(md.getColumnLabel(i), v);
            }
        }
        return m;
    }

    static List<Map<String, Object>> rows(ResultSet r) throws SQLException {
        List<Map<String, Object>> a = new ArrayList<>();
        while (r.next()) {
            a.add(row(r));
        }
        return a;
    }
}
