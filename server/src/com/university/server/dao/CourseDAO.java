package com.university.server.dao;

import com.university.server.service.CourseCapacityPolicy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Map;

public class CourseDAO {
    private static final String LIST =
            "SELECT c.course_id, c.course_name, c.description, c.schedule, c.capacity, "
                    + "c.capacity - COUNT(CASE WHEN e.status = 'ACTIVE' THEN 1 END) seats_available, "
                    + "COUNT(CASE WHEN e.status = 'ACTIVE' THEN 1 END) enrolled_count, "
                    + "c.instructor_id, iu.full_name instructor_name, i.department "
                    + "FROM Courses c "
                    + "LEFT JOIN Enrollments e ON e.course_id = c.course_id "
                    + "LEFT JOIN Instructors i ON i.instructor_id = c.instructor_id "
                    + "LEFT JOIN Users iu ON iu.user_id = i.user_id";

    public List<Map<String, Object>> all(String keyword, String department) throws SQLException {
        String sql = LIST
                + " WHERE (? = '' OR c.course_name LIKE CONCAT('%', ?, '%') "
                + "OR c.description LIKE CONCAT('%', ?, '%') OR i.department LIKE CONCAT('%', ?, '%')) "
                + "AND (? = '' OR i.department LIKE CONCAT('%', ?, '%')) "
                + "GROUP BY c.course_id, iu.full_name, i.department "
                + "ORDER BY c.course_name";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(sql)) {
            for (int n = 1; n <= 4; n++) {
                p.setString(n, keyword);
            }
            p.setString(5, department);
            p.setString(6, department);
            try (ResultSet r = p.executeQuery()) {
                return UserDAO.rows(r);
            }
        }
    }

    public List<Map<String, Object>> assigned(int instructorId) throws SQLException {
        String sql = LIST
                + " WHERE c.instructor_id = ? "
                + "GROUP BY c.course_id, iu.full_name, i.department "
                + "ORDER BY c.course_name";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, instructorId);
            try (ResultSet r = p.executeQuery()) {
                return UserDAO.rows(r);
            }
        }
    }

    public void save(String op, Map<String, Object> d) throws SQLException {
        if ("DELETE".equals(op)) {
            if (UserDAO.num(d, "courseId", 0) < 1) {
                throw new SQLException("Choose a valid course");
            }
            try (Connection c = DatabaseConnection.open();
                 PreparedStatement p = c.prepareStatement("DELETE FROM Courses WHERE course_id = ?")) {
                p.setInt(1, UserDAO.num(d, "courseId", 0));
                if (p.executeUpdate() == 0) {
                    throw new SQLException("Course not found");
                }
            }
            return;
        }

        if (!"ADD".equals(op) && !"UPDATE".equals(op)) {
            throw new SQLException("Unsupported course operation");
        }

        String courseName = UserDAO.str(d, "courseName");
        if (courseName.isBlank() || courseName.length() > 150
                || UserDAO.num(d, "capacity", 0) < 1
                || ("UPDATE".equals(op) && UserDAO.num(d, "courseId", 0) < 1)) {
            throw new SQLException("Enter a course name up to 150 characters and a positive capacity");
        }

        String schedule = UserDAO.str(d, "schedule");
        if (schedule.length() > 255) {
            throw new SQLException("Schedule must be 255 characters or fewer");
        }

        try (Connection c = DatabaseConnection.open()) {
            c.setAutoCommit(false);
            try {
                String sql = "ADD".equals(op)
                        ? "INSERT INTO Courses(course_name, description, schedule, capacity, instructor_id) VALUES(?, ?, ?, ?, ?)"
                        : "UPDATE Courses SET course_name = ?, description = ?, schedule = ?, capacity = ?, instructor_id = ? WHERE course_id = ?";

                if ("UPDATE".equals(op)) {
                    int id = UserDAO.num(d, "courseId", 0);
                    int active;
                    try (PreparedStatement lock = c.prepareStatement("SELECT course_id FROM Courses WHERE course_id = ? FOR UPDATE")) {
                        lock.setInt(1, id);
                        try (ResultSet r = lock.executeQuery()) {
                            if (!r.next()) {
                                throw new SQLException("Course not found");
                            }
                        }
                    }
                    try (PreparedStatement count = c.prepareStatement("SELECT COUNT(*) FROM Enrollments WHERE course_id = ? AND status = 'ACTIVE'")) {
                        count.setInt(1, id);
                        try (ResultSet r = count.executeQuery()) {
                            r.next();
                            active = r.getInt(1);
                        }
                    }
                    CourseCapacityPolicy.ensureCapacityCanBeSet(UserDAO.num(d, "capacity", 0), active);
                }

                try (PreparedStatement p = c.prepareStatement(sql)) {
                    p.setString(1, courseName);
                    p.setString(2, UserDAO.str(d, "description"));
                    p.setString(3, schedule.isBlank() ? null : schedule);
                    p.setInt(4, UserDAO.num(d, "capacity", 1));
                    Object iid = d.get("instructorId");
                    if (iid == null || iid.toString().isBlank()) {
                        p.setNull(5, Types.INTEGER);
                    } else {
                        p.setInt(5, Integer.parseInt(iid.toString()));
                    }
                    if ("UPDATE".equals(op)) {
                        p.setInt(6, UserDAO.num(d, "courseId", 0));
                    }
                    if (p.executeUpdate() == 0 && "UPDATE".equals(op)) {
                        throw new SQLException("Course not found");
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

    public List<Map<String, Object>> instructors() throws SQLException {
        String sql = "SELECT i.instructor_id, u.full_name, i.department "
                + "FROM Instructors i JOIN Users u ON u.user_id = i.user_id "
                + "ORDER BY u.full_name";
        try (Connection c = DatabaseConnection.open();
             PreparedStatement p = c.prepareStatement(sql);
             ResultSet r = p.executeQuery()) {
            return UserDAO.rows(r);
        }
    }
}
