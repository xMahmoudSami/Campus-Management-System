package com.university.server.service;

import com.university.server.dao.EnrollmentDAO;
import com.university.server.dao.GradeDAO;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class EnrollmentService {
    private static final ConcurrentMap<Integer, Object> COURSE_LOCKS = new ConcurrentHashMap<>();
    private final EnrollmentDAO dao = new EnrollmentDAO();
    private final GradeDAO grades = new GradeDAO();

    public void register(int studentId, int courseId) throws SQLException {
        withCourseLock(courseId, () -> dao.register(studentId, courseId));
    }

    public void drop(int studentId, int courseId) throws SQLException {
        withCourseLock(courseId, () -> dao.drop(studentId, courseId));
    }

    public static void withCourseLock(int courseId, SqlOperation operation) throws SQLException {
        synchronized (COURSE_LOCKS.computeIfAbsent(courseId, key -> new Object())) {
            operation.run();
        }
    }

    @FunctionalInterface
    public interface SqlOperation {
        void run() throws SQLException;
    }

    public List<Map<String, Object>> enrolled(int studentId) throws SQLException {
        return dao.myCourses(studentId);
    }

    public List<Map<String, Object>> grades(int studentId) throws SQLException {
        return grades.grades(studentId);
    }
}
