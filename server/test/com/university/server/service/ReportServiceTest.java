package com.university.server.service;

import com.university.server.dao.CourseDAO;
import com.university.server.dao.EnrollmentDAO;
import com.university.server.dao.GradeDAO;
import com.university.server.dao.UserDAO;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportServiceTest {

    @Test
    void studentReportIsScopedToOwnDataAndOmitsSecrets() throws SQLException {
        ReportService service = new ReportService(
                new StubUserDAO(),
                new StubCourseDAO(),
                new StubEnrollmentDAO(),
                new StubGradeDAO()
        );
        Map<String, Object> student = Map.of(
                "user_id", 10,
                "student_id", 10,
                "username", "student1",
                "full_name", "Sara Tarek",
                "role", "STUDENT",
                "email", "sara@university.edu",
                "department", "CS",
                "academic_year", 3
        );

        Map<String, Object> academic = service.buildReport(student, "STUDENT_ACADEMIC");
        assertEquals("STUDENT_ACADEMIC", academic.get("reportType"));
        List<Map<String, Object>> rows = asMapList(academic.get("rows"));
        assertEquals(1, rows.size());
        assertEquals("Database Systems", rows.get(0).get("course_name"));
        assertFalse(rows.get(0).containsKey("password_hash"));

        Map<String, Object> enrollments = service.buildReport(student, "STUDENT_ENROLLMENTS");
        List<Map<String, Object>> enrollRows = asMapList(enrollments.get("rows"));
        assertEquals(1, enrollRows.size());
        assertEquals("Mon/Wed 10:00", enrollRows.get(0).get("schedule"));
    }

    @Test
    void studentCannotAccessInstructorOrAdminReports() {
        ReportService service = new ReportService(
                new StubUserDAO(),
                new StubCourseDAO(),
                new StubEnrollmentDAO(),
                new StubGradeDAO()
        );
        Map<String, Object> student = Map.of("user_id", 10, "full_name", "Sara", "role", "STUDENT");

        SQLException ex1 = assertThrows(SQLException.class, () -> service.buildReport(student, "INSTRUCTOR_COURSES"));
        assertNotNull(ex1.getMessage());
        SQLException ex2 = assertThrows(SQLException.class, () -> service.buildReport(student, "ADMIN_USER_DIRECTORY"));
        assertNotNull(ex2.getMessage());
    }

    @Test
    void instructorReportIsScopedToAssignedCoursesOnly() throws SQLException {
        ReportService service = new ReportService(
                new StubUserDAO(),
                new StubCourseDAO(),
                new StubEnrollmentDAO(),
                new StubGradeDAO()
        );
        Map<String, Object> instructor = Map.of(
                "user_id", 20,
                "instructor_id", 20,
                "username", "instructor1",
                "full_name", "Dr. Omar Farouk",
                "role", "INSTRUCTOR",
                "instructor_department", "CS"
        );

        Map<String, Object> coursesReport = service.buildReport(instructor, "INSTRUCTOR_COURSES");
        List<Map<String, Object>> courseRows = asMapList(coursesReport.get("rows"));
        assertEquals(1, courseRows.size());
        assertEquals("Database Systems", courseRows.get(0).get("course_name"));

        Map<String, Object> rosterReport = service.buildReport(instructor, "INSTRUCTOR_ROSTER");
        List<Map<String, Object>> rosterRows = asMapList(rosterReport.get("rows"));
        assertEquals(1, rosterRows.size());
        assertEquals("Sara Tarek", rosterRows.get(0).get("full_name"));

        SQLException ex = assertThrows(SQLException.class, () -> service.buildReport(instructor, "ADMIN_COURSE_CATALOG"));
        assertNotNull(ex.getMessage());
    }

    @Test
    void adminReportsWorkAndNeverExposePasswordHashes() throws SQLException {
        ReportService service = new ReportService(
                new StubUserDAO(),
                new StubCourseDAO(),
                new StubEnrollmentDAO(),
                new StubGradeDAO()
        );
        Map<String, Object> admin = Map.of(
                "user_id", 1,
                "username", "admin1",
                "full_name", "Nadia Hassan",
                "role", "ADMIN"
        );

        Map<String, Object> dir = service.buildReport(admin, "ADMIN_USER_DIRECTORY");
        List<Map<String, Object>> users = asMapList(dir.get("rows"));
        assertEquals(2, users.size());
        assertTrue(users.stream().noneMatch(u -> u.containsKey("password_hash")));

        Map<String, Object> summary = service.buildReport(admin, "ADMIN_ENROLLMENT_SUMMARY");
        assertFalse(asMapList(summary.get("rows")).isEmpty());

        Map<String, Object> catalog = service.buildReport(admin, "ADMIN_COURSE_CATALOG");
        assertFalse(asMapList(catalog.get("rows")).isEmpty());
    }

    @Test
    void emptyDatasetAndInvalidReportTypeHandledSafely() throws SQLException {
        ReportService emptyService = new ReportService(
                new UserDAO() {
                    @Override
                    public List<Map<String, Object>> users() {
                        return List.of();
                    }

                    @Override
                    public Map<String, Object> profile(int uid) {
                        return Map.of("user_id", uid, "full_name", "Empty Student", "department", "CS", "academic_year", 1, "email", "empty@university.edu");
                    }
                },
                new CourseDAO() {
                    @Override
                    public List<Map<String, Object>> all(String keyword, String department) {
                        return List.of();
                    }

                    @Override
                    public List<Map<String, Object>> assigned(int instructorId) {
                        return List.of();
                    }
                },
                new EnrollmentDAO() {
                    @Override
                    public List<Map<String, Object>> myCourses(int studentId) {
                        return List.of();
                    }
                },
                new GradeDAO() {
                    @Override
                    public List<Map<String, Object>> grades(int studentId) {
                        return List.of();
                    }

                    @Override
                    public Map<String, Object> reports() {
                        return Map.of("students", 0, "activeEnrollments", 0, "courses", List.of());
                    }
                }
        );

        Map<String, Object> student = Map.of("user_id", 99, "student_id", 99, "full_name", "Empty Student", "role", "STUDENT");
        Map<String, Object> report = emptyService.buildReport(student, "STUDENT_ACADEMIC");
        assertTrue(asMapList(report.get("rows")).isEmpty());
        assertFalse(asStringList(report.get("keys")).isEmpty());

        SQLException ex = assertThrows(SQLException.class, () -> emptyService.buildReport(student, "UNKNOWN_REPORT"));
        assertNotNull(ex.getMessage());
    }

    private static List<Map<String, Object>> asMapList(Object value) {
        if (!(value instanceof List<?> raw)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            if (item instanceof Map<?, ?> m) {
                Map<String, Object> copy = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    copy.put(String.valueOf(e.getKey()), e.getValue());
                }
                out.add(copy);
            }
        }
        return out;
    }

    private static List<String> asStringList(Object value) {
        if (!(value instanceof List<?> raw)) {
            return List.of();
        }
        return raw.stream().map(o -> Objects.toString(o, "")).toList();
    }

    private static final class StubUserDAO extends UserDAO {
        @Override
        public List<Map<String, Object>> users() {
            return List.of(
                    Map.of("user_id", 10, "username", "student1", "full_name", "Sara Tarek", "email", "sara@university.edu", "role", "STUDENT", "department", "CS", "academic_year", 3),
                    Map.of("user_id", 20, "username", "instructor1", "full_name", "Dr. Omar Farouk", "email", "omar@university.edu", "role", "INSTRUCTOR", "department", "CS")
            );
        }

        @Override
        public Map<String, Object> profile(int uid) {
            return Map.of("user_id", uid, "student_id", uid, "full_name", "Sara Tarek", "email", "sara@university.edu", "department", "CS", "academic_year", 3);
        }
    }

    private static final class StubCourseDAO extends CourseDAO {
        @Override
        public List<Map<String, Object>> all(String keyword, String department) {
            return List.of(
                    Map.of("course_id", 2, "course_name", "Database Systems", "description", "SQL", "schedule", "Mon/Wed 10:00", "capacity", 30, "enrolled_count", 1, "seats_available", 29, "instructor_id", 20, "instructor_name", "Dr. Omar Farouk", "department", "CS"),
                    Map.of("course_id", 3, "course_name", "Linear Algebra", "description", "Math", "schedule", "Tue/Thu 12:00", "capacity", 25, "enrolled_count", 0, "seats_available", 25, "instructor_id", 21, "instructor_name", "Dr. Mona Saeed", "department", "Math")
            );
        }

        @Override
        public List<Map<String, Object>> assigned(int instructorId) {
            return instructorId == 20
                    ? List.of(Map.of("course_id", 2, "course_name", "Database Systems", "schedule", "Mon/Wed 10:00", "capacity", 30, "enrolled_count", 1, "seats_available", 29, "department", "CS"))
                    : List.of();
        }
    }

    private static final class StubEnrollmentDAO extends EnrollmentDAO {
        @Override
        public List<Map<String, Object>> myCourses(int studentId) {
            return studentId == 10
                    ? List.of(Map.of("enrollment_id", 100, "course_id", 2, "course_name", "Database Systems", "instructor_name", "Dr. Omar Farouk", "schedule", "Mon/Wed 10:00", "department", "CS", "status", "ACTIVE"))
                    : List.of();
        }

        @Override
        public List<Map<String, Object>> classList(int courseId) {
            return courseId == 2
                    ? List.of(Map.of("enrollment_id", 100, "student_id", 10, "full_name", "Sara Tarek", "email", "sara@university.edu", "department", "CS", "academic_year", 3, "grade", "A", "remarks", "Excellent"))
                    : List.of();
        }
    }

    private static final class StubGradeDAO extends GradeDAO {
        @Override
        public List<Map<String, Object>> grades(int studentId) {
            return studentId == 10
                    ? List.of(Map.of("course_id", 2, "course_name", "Database Systems", "instructor_name", "Dr. Omar Farouk", "schedule", "Mon/Wed 10:00", "score", 92.5, "letter_grade", "A"))
                    : List.of();
        }

        @Override
        public Map<String, Object> reports() {
            return Map.of(
                    "students", 1,
                    "activeEnrollments", 1,
                    "courses", List.of(Map.of("course_id", 2, "course_name", "Database Systems", "capacity", 30, "enrolled_count", 1, "available_seats", 29))
            );
        }
    }
}
