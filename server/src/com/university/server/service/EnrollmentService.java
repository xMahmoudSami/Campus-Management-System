package com.university.server.service;

// Import Enrollment/Course Models and the DAOs this service coordinates
import com.university.server.dao.CourseDAO;
import com.university.server.dao.DatabaseConnection;
import com.university.server.dao.EnrollmentDAO;


import java.sql.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;


public class EnrollmentService {

    // Create DAO objects to communicate with the database
    private final EnrollmentDAO enrollmentDAO = new EnrollmentDAO();
    private final CourseDAO courseDAO = new CourseDAO();

    // ⚠️ CONCURRENCY: one lock object PER course_id.
    // Two students registering for DIFFERENT courses must not block each other,
    // but two students registering for the SAME course (the "last seat" case)
    // must be serialized. A single global lock would be correct but would
    // needlessly block unrelated courses; a per-course lock keeps registration
    // for other courses fully concurrent.
    // ConcurrentHashMap is used because multiple ClientHandler threads may
    // call getLockFor(...) for different (or the same) course at the same time.
    private static final ConcurrentHashMap<Integer, Object> courseLocks = new ConcurrentHashMap<>();

    private Object getLockFor(int courseId) {
        return courseLocks.computeIfAbsent(courseId, id -> new Object());
    }


    // 1. Register Course
    //
    // This is the method the "last available seat" requirement is about.
    // Flow:
    //   1) validate inputs
    //   2) synchronize on a lock specific to this courseId
    //   3) INSIDE the lock: open one transaction, re-check the seat count,
    //      insert/reactivate the enrollment, commit
    //   4) release the lock when the block exits (even on exception)
    //
    // Why both the lock AND the transaction are needed:
    //   - The lock stops two threads in THIS server process from both
    //     reading "1 seat left" before either one writes.
    //   - The transaction (commit/rollback) keeps the DB write atomic and
    //     safe to roll back if something fails mid-operation.
    public EnrollmentResult registerCourse(int studentId, int courseId) {

        if (studentId <= 0 || courseId <= 0) {
            return EnrollmentResult.failure("Invalid student or course ID.");
        }

        // 🔒 Critical section: only one thread at a time may register
        // a student into THIS specific course.
        synchronized (getLockFor(courseId)) {

            Connection con = null;
            try {
                con = DatabaseConnection.getConnection();
                DatabaseConnection.beginTransaction(con);

                // Re-check capacity INSIDE the transaction/lock, not before it.
                // courseDAO.getCourseById() is a plain read and is fine to call
                // here since we already hold the per-course lock.
                var course = courseDAO.getCourseById(courseId);
                if (course == null) {
                    DatabaseConnection.rollbackTransaction(con);
                    return EnrollmentResult.failure("Course not found.");
                }

                int enrolledCount = enrollmentDAO.countActiveEnrollments(con, courseId);
                if (enrolledCount >= course.getCapacity()) {
                    DatabaseConnection.rollbackTransaction(con);
                    return EnrollmentResult.failure("Course is full.");
                }

                // Duplicate-prevention: is the student already ACTIVE in this course?
                if (enrollmentDAO.isAlreadyEnrolled(con, studentId, courseId)) {
                    DatabaseConnection.rollbackTransaction(con);
                    return EnrollmentResult.failure("Student is already enrolled in this course.");
                }

                // Schema has UNIQUE(student_id, course_id): if the student previously
                // DROPPED this course, there is already a row for this pair, so we
                // must UPDATE (reactivate) it instead of INSERTing a new one.
                var existing = enrollmentDAO.findEnrollment(con, studentId, courseId);
                Date today = new Date(System.currentTimeMillis());

                if (existing != null) {
                    boolean reactivated = enrollmentDAO.reactivateEnrollment(con, existing.getEnrollmentId(), today);
                    if (!reactivated) {
                        DatabaseConnection.rollbackTransaction(con);
                        return EnrollmentResult.failure("Failed to re-register for course.");
                    }
                    DatabaseConnection.commitTransaction(con);
                    return EnrollmentResult.success(existing.getEnrollmentId());
                } else {
                    var enrollment = new com.university.shared.model.Enrollment();
                    enrollment.setStudentId(studentId);
                    enrollment.setCourseId(courseId);
                    enrollment.setEnrollmentDate(today);
                    enrollment.setStatus("ACTIVE");

                    int enrollmentId = enrollmentDAO.insertEnrollment(con, enrollment);
                    if (enrollmentId == -1) {
                        DatabaseConnection.rollbackTransaction(con);
                        return EnrollmentResult.failure("Failed to register for course.");
                    }
                    DatabaseConnection.commitTransaction(con);
                    return EnrollmentResult.success(enrollmentId);
                }

            } catch (SQLException e) {
                DatabaseConnection.rollbackTransaction(con);
                return EnrollmentResult.failure("Database error during registration: " + e.getMessage());
            } finally {
                DatabaseConnection.closeConnection(con);
            }
        }
    }


    // 2. Drop Course
    //
    // Dropping doesn't compete for a limited resource the way registering does
    // (freeing a seat can't cause an over-capacity conflict), so it does not
    // need the course-level lock — a plain transaction is enough.
    public boolean dropCourse(int studentId, int courseId) {

        if (studentId <= 0 || courseId <= 0) {
            return false;
        }

        Connection con = null;
        try {
            con = DatabaseConnection.getConnection();
            DatabaseConnection.beginTransaction(con);

            boolean dropped = enrollmentDAO.dropEnrollment(con, studentId, courseId);

            if (dropped) {
                DatabaseConnection.commitTransaction(con);
            } else {
                DatabaseConnection.rollbackTransaction(con);
            }
            return dropped;

        } catch (SQLException e) {
            DatabaseConnection.rollbackTransaction(con);
            return false;
        } finally {
            DatabaseConnection.closeConnection(con);
        }
    }


    // 3. View Grades / My Courses — get a student's active enrollments
    public List<com.university.shared.model.Enrollment> getStudentEnrollments(int studentId) throws SQLException {

        if (studentId <= 0) {
            return List.of();
        }

        return enrollmentDAO.getActiveEnrollmentsByStudentId(studentId);
    }


    // 4. Get Class List — get all active enrollments for a course (instructor view)
    public List<com.university.shared.model.Enrollment> getClassList(int courseId) throws SQLException {

        if (courseId <= 0) {
            return List.of();
        }

        return enrollmentDAO.getActiveEnrollmentsByCourseId(courseId);
    }


    // Result wrapper so ClientHandler can build a SUCCESS/ERROR Response
    // without EnrollmentService depending on the protocol classes directly.
    public static class EnrollmentResult {
        private final boolean success;
        private final String message;
        private final int enrollmentId;

        private EnrollmentResult(boolean success, String message, int enrollmentId) {
            this.success = success;
            this.message = message;
            this.enrollmentId = enrollmentId;
        }

        public static EnrollmentResult success(int enrollmentId) {
            return new EnrollmentResult(true, "Registration successful.", enrollmentId);
        }

        public static EnrollmentResult failure(String message) {
            return new EnrollmentResult(false, message, -1);
        }

        public boolean isSuccess() {
            return success;
        }

        public String getMessage() {
            return message;
        }

        public int getEnrollmentId() {
            return enrollmentId;
        }
    }
}