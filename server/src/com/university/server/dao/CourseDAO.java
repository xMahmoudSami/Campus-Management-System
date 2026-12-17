package com.university.server.dao;

import com.university.server.service.CourseCapacityPolicy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// Manages course catalog queries, Admin CRUD, audit logging, and course-update notifications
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
        save(op, d, null);
    }

    // Create, update, or delete a course inside a transaction with audit logging and notifications
    public void save(String op, Map<String, Object> d, Map<String, Object> actor) throws SQLException {
        String adminLabel = actor == null ? "Admin"
                : (UserDAO.str(actor, "full_name").isBlank() ? UserDAO.str(actor, "username") : UserDAO.str(actor, "full_name"));

        if ("DELETE".equals(op)) {
            int courseId = UserDAO.num(d, "courseId", 0);
            if (courseId < 1) {
                throw new SQLException("Choose a valid course");
            }
            try (Connection c = DatabaseConnection.open()) {
                c.setAutoCommit(false);
                try {
                    Map<String, Object> before = findCourseSnapshot(c, courseId, false);
                    try (PreparedStatement p = c.prepareStatement("DELETE FROM Courses WHERE course_id = ?")) {
                        p.setInt(1, courseId);
                        if (p.executeUpdate() == 0) {
                            throw new SQLException("Course not found");
                        }
                    }
                    String courseName = before == null ? ("Course #" + courseId) : UserDAO.str(before, "course_name");
                    AuditDAO.record(
                            c,
                            actor,
                            "DELETE",
                            "COURSE",
                            courseId,
                            courseName,
                            "Admin " + adminLabel + " deleted course '" + courseName + "'",
                            Map.of("courseId", courseId, "courseName", courseName)
                    );
                    c.commit();
                } catch (SQLException e) {
                    c.rollback();
                    throw e;
                } catch (RuntimeException e) {
                    c.rollback();
                    throw new SQLException(e);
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

                Map<String, Object> before = null;
                if ("UPDATE".equals(op)) {
                    int id = UserDAO.num(d, "courseId", 0);
                    before = findCourseSnapshot(c, id, true);
                    if (before == null) {
                        throw new SQLException("Course not found");
                    }
                    int active;
                    try (PreparedStatement count = c.prepareStatement("SELECT COUNT(*) FROM Enrollments WHERE course_id = ? AND status = 'ACTIVE'")) {
                        count.setInt(1, id);
                        try (ResultSet r = count.executeQuery()) {
                            r.next();
                            active = r.getInt(1);
                        }
                    }
                    CourseCapacityPolicy.ensureCapacityCanBeSet(UserDAO.num(d, "capacity", 0), active);
                }

                Object iid = d.get("instructorId");
                Integer newInstructorId = (iid == null || iid.toString().isBlank()) ? null : Integer.valueOf(iid.toString());
                int courseId = UserDAO.num(d, "courseId", 0);

                try (PreparedStatement p = "ADD".equals(op)
                        ? c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)
                        : c.prepareStatement(sql)) {
                    p.setString(1, courseName);
                    p.setString(2, UserDAO.str(d, "description"));
                    p.setString(3, schedule.isBlank() ? null : schedule);
                    p.setInt(4, UserDAO.num(d, "capacity", 1));
                    if (newInstructorId == null) {
                        p.setNull(5, Types.INTEGER);
                    } else {
                        p.setInt(5, newInstructorId);
                    }
                    if ("UPDATE".equals(op)) {
                        p.setInt(6, courseId);
                    }
                    if (p.executeUpdate() == 0 && "UPDATE".equals(op)) {
                        throw new SQLException("Course not found");
                    }
                    if ("ADD".equals(op)) {
                        try (ResultSet g = p.getGeneratedKeys()) {
                            if (g.next()) {
                                courseId = g.getInt(1);
                            }
                        }
                    }
                }

                String newInstructorName = findInstructorName(c, newInstructorId);
                if ("ADD".equals(op)) {
                    String instrText = newInstructorName.isBlank() ? "unassigned" : "instructor: " + newInstructorName;
                    AuditDAO.record(
                            c,
                            actor,
                            "CREATE",
                            "COURSE",
                            courseId,
                            courseName,
                            "Admin " + adminLabel + " created course '" + courseName + "' (capacity: "
                                    + UserDAO.num(d, "capacity", 1) + ", " + instrText + ")",
                            Map.of("courseId", courseId, "capacity", UserDAO.num(d, "capacity", 1), "instructor", newInstructorName)
                    );
                } else {
                    String changes = summarizeCourseChanges(before, courseName, UserDAO.str(d, "description"),
                            schedule, UserDAO.num(d, "capacity", 1), newInstructorId, newInstructorName);
                    AuditDAO.record(
                            c,
                            actor,
                            "UPDATE",
                            "COURSE",
                            courseId,
                            courseName,
                            "Admin " + adminLabel + " updated course '" + courseName + "'"
                                    + (changes.isBlank() ? "" : " (" + changes + ")"),
                            Map.of("courseId", courseId, "changedFields", changes)
                    );
                    if (!changes.isBlank()) {
                        notifyCourseUpdated(c, courseId, courseName, changes, before, newInstructorId);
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

    private static Map<String, Object> findCourseSnapshot(Connection c, int courseId, boolean forUpdate) throws SQLException {
        String sql = "SELECT c.course_id, c.course_name, c.description, c.schedule, c.capacity, c.instructor_id, "
                + "u.full_name AS instructor_name "
                + "FROM Courses c "
                + "LEFT JOIN Instructors i ON i.instructor_id = c.instructor_id "
                + "LEFT JOIN Users u ON u.user_id = i.user_id "
                + "WHERE c.course_id = ?" + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, courseId);
            try (ResultSet r = p.executeQuery()) {
                List<Map<String, Object>> list = UserDAO.rows(r);
                return list.isEmpty() ? null : list.get(0);
            }
        }
    }

    private static String findInstructorName(Connection c, Integer instructorId) throws SQLException {
        if (instructorId == null || instructorId < 1) {
            return "";
        }
        String sql = "SELECT u.full_name FROM Instructors i JOIN Users u ON u.user_id = i.user_id WHERE i.instructor_id = ?";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, instructorId);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Objects.toString(r.getString(1), "") : "";
            }
        }
    }

    private static String summarizeCourseChanges(
            Map<String, Object> before,
            String newName,
            String newDesc,
            String newSchedule,
            int newCapacity,
            Integer newInstructorId,
            String newInstructorName) {
        if (before == null) {
            return "";
        }
        List<String> changed = new ArrayList<>();
        String oldName = UserDAO.str(before, "course_name");
        if (!Objects.equals(oldName, newName)) {
            changed.add("name: " + oldName + " -> " + newName);
        }
        if (!Objects.equals(UserDAO.str(before, "description"), newDesc)) {
            changed.add("description");
        }
        if (!Objects.equals(UserDAO.str(before, "schedule"), newSchedule)) {
            changed.add("schedule");
        }
        int oldCapacity = UserDAO.num(before, "capacity", 0);
        if (oldCapacity != newCapacity) {
            changed.add("capacity: " + oldCapacity + " -> " + newCapacity);
        }
        Integer oldInstructorId = before.get("instructor_id") instanceof Number n ? n.intValue() : null;
        if (!Objects.equals(oldInstructorId, newInstructorId)) {
            String oldInstr = UserDAO.str(before, "instructor_name");
            String from = oldInstr.isBlank() ? "Unassigned" : oldInstr;
            String to = newInstructorName.isBlank() ? "Unassigned" : newInstructorName;
            changed.add("instructor: " + from + " -> " + to);
        }
        return String.join(", ", changed);
    }

    // Notify active enrolled students (and newly assigned instructor) of course changes
    private static void notifyCourseUpdated(
            Connection c,
            int courseId,
            String courseName,
            String changes,
            Map<String, Object> before,
            Integer newInstructorId) throws SQLException {
        String title = "Course updated: " + courseName;
        String desc = "Updated details for " + courseName + ": " + changes;
        String studentSql = "SELECT s.user_id FROM Enrollments e "
                + "JOIN Students s ON s.student_id = e.student_id "
                + "WHERE e.course_id = ? AND e.status = 'ACTIVE'";
        try (PreparedStatement p = c.prepareStatement(studentSql)) {
            p.setInt(1, courseId);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    NotificationDAO.create(
                            c,
                            r.getInt(1),
                            "COURSE_UPDATED",
                            title,
                            desc,
                            "COURSE",
                            (long) courseId
                    );
                }
            }
        }

        Integer oldInstructorId = (before != null && before.get("instructor_id") instanceof Number n) ? n.intValue() : null;
        if (newInstructorId != null && !Objects.equals(oldInstructorId, newInstructorId)) {
            try (PreparedStatement p = c.prepareStatement("SELECT user_id FROM Instructors WHERE instructor_id = ?")) {
                p.setInt(1, newInstructorId);
                try (ResultSet r = p.executeQuery()) {
                    if (r.next()) {
                        NotificationDAO.create(
                                c,
                                r.getInt(1),
                                "COURSE_UPDATED",
                                "Course assigned: " + courseName,
                                "You have been assigned to teach " + courseName + ".",
                                "COURSE",
                                (long) courseId
                        );
                    }
                }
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
