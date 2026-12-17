package com.university.server.service;

import com.university.server.dao.EnrollmentDAO;
import com.university.server.dao.GradeDAO;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

// Coordinates student course registration, drops, and grade lookups with per-course locking
public class EnrollmentService {
    private static final ConcurrentMap<Integer, Object> COURSE_LOCKS = new ConcurrentHashMap<>();
    private final EnrollmentDAO dao = new EnrollmentDAO();
    private final GradeDAO grades = new GradeDAO();

    // Register student under a per-course lock to prevent capacity races
    public void register(int studentId, int courseId) throws SQLException {
        withCourseLock(courseId, () -> dao.register(studentId, courseId));
    }

    // Drop active enrollment under the per-course lock
    public void drop(int studentId, int courseId) throws SQLException {
        withCourseLock(courseId, () -> dao.drop(studentId, courseId));
    }

    // Serialize enrollment mutations per course ID
    public static void withCourseLock(int courseId, SqlOperation operation) throws SQLException {
        synchronized (COURSE_LOCKS.computeIfAbsent(courseId, key -> new Object())) {
            operation.run();
        }
    }

    @FunctionalInterface
    public interface SqlOperation {
        void run() throws SQLException;
    }

    // Return student's active enrolled courses
    public List<Map<String, Object>> enrolled(int studentId) throws SQLException {
        return dao.myCourses(studentId);
    }

    // Return student's published grades
    public List<Map<String, Object>> grades(int studentId) throws SQLException {
        return grades.grades(studentId);
    }
}
