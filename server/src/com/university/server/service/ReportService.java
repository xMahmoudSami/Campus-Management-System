package com.university.server.service;

import com.university.server.dao.CourseDAO;
import com.university.server.dao.EnrollmentDAO;
import com.university.server.dao.GradeDAO;
import com.university.server.dao.UserDAO;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Builds strictly role-scoped academic and administrative reports on the server.
 */
public class ReportService {
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final UserDAO userDao;
    private final CourseDAO courseDao;
    private final EnrollmentDAO enrollmentDao;
    private final GradeDAO gradeDao;

    public ReportService() {
        this(new UserDAO(), new CourseDAO(), new EnrollmentDAO(), new GradeDAO());
    }

    public ReportService(UserDAO userDao, CourseDAO courseDao, EnrollmentDAO enrollmentDao, GradeDAO gradeDao) {
        this.userDao = userDao;
        this.courseDao = courseDao;
        this.enrollmentDao = enrollmentDao;
        this.gradeDao = gradeDao;
    }

    // Route report request to the caller's role-specific builder
    public Map<String, Object> buildReport(Map<String, Object> sessionUser, String rawReportType) throws SQLException {
        if (sessionUser == null) {
            throw new SQLException("Session expired. Please sign in again.");
        }
        String role = Objects.toString(sessionUser.get("role"), "").toUpperCase(Locale.ROOT);
        String type = rawReportType == null ? "" : rawReportType.trim().toUpperCase(Locale.ROOT);
        if (type.isEmpty()) {
            type = defaultTypeForRole(role);
        }

        return switch (role) {
            case "STUDENT" -> buildStudentReport(sessionUser, type);
            case "INSTRUCTOR" -> buildInstructorReport(sessionUser, type);
            case "ADMIN" -> buildAdminReport(sessionUser, type);
            default -> throw new SQLException("Unsupported role for reporting");
        };
    }

    private static String defaultTypeForRole(String role) throws SQLException {
        return switch (role) {
            case "STUDENT" -> "STUDENT_ACADEMIC";
            case "INSTRUCTOR" -> "INSTRUCTOR_COURSES";
            case "ADMIN" -> "ADMIN_ENROLLMENT_SUMMARY";
            default -> throw new SQLException("Unsupported role for reporting");
        };
    }

    // Build student-scoped academic or enrollment report
    private Map<String, Object> buildStudentReport(Map<String, Object> sessionUser, String type) throws SQLException {
        if (!"STUDENT_ACADEMIC".equals(type) && !"STUDENT_ENROLLMENTS".equals(type)) {
            throw new SQLException("This report is not permitted for your role");
        }
        int uid = num(sessionUser, "user_id");
        int studentId = num(sessionUser, "student_id");
        Map<String, Object> profile = userDao.profile(uid);
        List<Map<String, Object>> grades = gradeDao.grades(studentId);

        long gradedCount = grades.stream()
                .filter(r -> !Objects.toString(r.get("grade"), "").isBlank())
                .count();
        long pendingCount = grades.size() - gradedCount;

        List<Map<String, Object>> metadata = new ArrayList<>();
        if (profile != null) {
            metadata.add(kv("Student ID", Objects.toString(profile.get("student_id"), "")));
            metadata.add(kv("Username", "@" + Objects.toString(profile.get("username"), "")));
            metadata.add(kv("Email", Objects.toString(profile.get("email"), "")));
            metadata.add(kv("Department", Objects.toString(profile.get("department"), "")));
            metadata.add(kv("Academic Year", Objects.toString(profile.get("academic_year"), "")));
        }

        List<Map<String, Object>> metrics = List.of(
                kv("Enrolled Courses", String.valueOf(grades.size())),
                kv("Published Grades", String.valueOf(gradedCount)),
                kv("Pending Grades", String.valueOf(pendingCount))
        );

        if ("STUDENT_ENROLLMENTS".equals(type)) {
            return envelope(
                    type,
                    "Student Course Schedule Report",
                    "Currently enrolled courses, instructors, and schedules.",
                    sessionUser,
                    metadata,
                    metrics,
                    List.of("course_name", "schedule", "instructor_name", "enrollment_date", "status"),
                    List.of("Course", "Schedule", "Instructor", "Enrolled Date", "Status"),
                    projectRows(grades, List.of("course_name", "schedule", "instructor_name", "enrollment_date", "status"))
            );
        }

        return envelope(
                type,
                "Student Academic Transcript & Results",
                "Personal academic profile, active courses, published grades, and instructor remarks.",
                sessionUser,
                metadata,
                metrics,
                List.of("course_name", "schedule", "instructor_name", "enrollment_date", "grade", "remarks"),
                List.of("Course", "Schedule", "Instructor", "Enrolled Date", "Grade", "Remarks"),
                projectRows(grades, List.of("course_name", "schedule", "instructor_name", "enrollment_date", "grade", "remarks"))
        );
    }

    // Build instructor-scoped courses or class roster report
    private Map<String, Object> buildInstructorReport(Map<String, Object> sessionUser, String type) throws SQLException {
        if (!"INSTRUCTOR_COURSES".equals(type) && !"INSTRUCTOR_ROSTER".equals(type)) {
            throw new SQLException("This report is not permitted for your role");
        }
        int instructorId = num(sessionUser, "instructor_id");
        List<Map<String, Object>> assigned = courseDao.assigned(instructorId);

        int totalCapacity = assigned.stream().mapToInt(r -> num(r, "capacity")).sum();
        int totalEnrolled = assigned.stream().mapToInt(r -> num(r, "enrolled_count")).sum();

        List<Map<String, Object>> metadata = List.of(
                kv("Instructor ID", String.valueOf(instructorId)),
                kv("Department", Objects.toString(sessionUser.get("instructor_department"), "")),
                kv("Email", Objects.toString(sessionUser.get("email"), ""))
        );
        List<Map<String, Object>> metrics = List.of(
                kv("Assigned Courses", String.valueOf(assigned.size())),
                kv("Total Enrolled", String.valueOf(totalEnrolled)),
                kv("Total Capacity", String.valueOf(totalCapacity))
        );

        if ("INSTRUCTOR_COURSES".equals(type)) {
            return envelope(
                    type,
                    "Instructor Assigned Courses Report",
                    "Assigned courses, schedules, capacity, and seat utilization.",
                    sessionUser,
                    metadata,
                    metrics,
                    List.of("course_name", "schedule", "department", "capacity", "enrolled_count", "seats_available"),
                    List.of("Course", "Schedule", "Department", "Capacity", "Enrolled", "Available Seats"),
                    projectRows(assigned, List.of("course_name", "schedule", "department", "capacity", "enrolled_count", "seats_available"))
            );
        }

        List<Map<String, Object>> rosterRows = new ArrayList<>();
        for (Map<String, Object> course : assigned) {
            int courseId = num(course, "course_id");
            String courseName = Objects.toString(course.get("course_name"), "");
            for (Map<String, Object> studentRow : enrollmentDao.classList(courseId)) {
                Map<String, Object> combined = new LinkedHashMap<>(studentRow);
                combined.put("course_name", courseName);
                rosterRows.add(combined);
            }
        }
        long gradedCount = rosterRows.stream()
                .filter(r -> !Objects.toString(r.get("grade"), "").isBlank())
                .count();
        List<Map<String, Object>> rosterMetrics = List.of(
                kv("Assigned Courses", String.valueOf(assigned.size())),
                kv("Enrolled Students", String.valueOf(rosterRows.size())),
                kv("Graded Entries", String.valueOf(gradedCount))
        );

        return envelope(
                type,
                "Instructor Class Roster & Grades Report",
                "Enrolled students and published grades across your assigned courses.",
                sessionUser,
                metadata,
                rosterMetrics,
                List.of("course_name", "full_name", "email", "department", "academic_year", "grade", "remarks"),
                List.of("Course", "Student", "Email", "Department", "Year", "Grade", "Remarks"),
                projectRows(rosterRows, List.of("course_name", "full_name", "email", "department", "academic_year", "grade", "remarks"))
        );
    }

    // Build system-wide administrative report (ADMIN only)
    private Map<String, Object> buildAdminReport(Map<String, Object> sessionUser, String type) throws SQLException {
        if (!"ADMIN_ENROLLMENT_SUMMARY".equals(type)
                && !"ADMIN_USER_DIRECTORY".equals(type)
                && !"ADMIN_COURSE_CATALOG".equals(type)) {
            throw new SQLException("Unsupported admin report type: " + type);
        }

        List<Map<String, Object>> users = userDao.users();
        List<Map<String, Object>> courses = courseDao.all("", "");
        Map<String, Object> summary = gradeDao.reports();

        long studentCount = users.stream().filter(u -> "STUDENT".equals(u.get("role"))).count();
        long instructorCount = users.stream().filter(u -> "INSTRUCTOR".equals(u.get("role"))).count();
        String activeEnrollments = Objects.toString(summary.get("activeEnrollments"), "0");

        List<Map<String, Object>> metadata = List.of(
                kv("Scope", "University-wide Administrative Report"),
                kv("Generated By", Objects.toString(sessionUser.get("full_name"), ""))
        );
        List<Map<String, Object>> metrics = List.of(
                kv("Students", String.valueOf(studentCount)),
                kv("Instructors", String.valueOf(instructorCount)),
                kv("Courses", String.valueOf(courses.size())),
                kv("Active Enrollments", activeEnrollments)
        );

        if ("ADMIN_USER_DIRECTORY".equals(type)) {
            return envelope(
                    type,
                    "University People Directory Report",
                    "All registered student and instructor accounts (credentials excluded).",
                    sessionUser,
                    metadata,
                    metrics,
                    List.of("user_id", "username", "full_name", "email", "role", "department", "academic_year"),
                    List.of("ID", "Username", "Full Name", "Email", "Role", "Department", "Year"),
                    projectRows(users, List.of("user_id", "username", "full_name", "email", "role", "department", "academic_year"))
            );
        }

        if ("ADMIN_COURSE_CATALOG".equals(type)) {
            return envelope(
                    type,
                    "University Course Catalog & Assignments",
                    "Complete course catalog, schedules, assigned instructors, and seat availability.",
                    sessionUser,
                    metadata,
                    metrics,
                    List.of("course_id", "course_name", "schedule", "instructor_name", "department", "capacity", "enrolled_count", "seats_available"),
                    List.of("ID", "Course", "Schedule", "Instructor", "Department", "Capacity", "Enrolled", "Available"),
                    projectRows(courses, List.of("course_id", "course_name", "schedule", "instructor_name", "department", "capacity", "enrolled_count", "seats_available"))
            );
        }

        List<Map<String, Object>> summaryCourses = toMapList(summary.get("courses"));
        return envelope(
                type,
                "University Enrollment & Capacity Summary",
                "System-wide registration totals and per-course seat utilization.",
                sessionUser,
                metadata,
                metrics,
                List.of("course_id", "course_name", "capacity", "enrolled_count", "available_seats"),
                List.of("ID", "Course", "Capacity", "Enrolled", "Available Seats"),
                projectRows(summaryCourses, List.of("course_id", "course_name", "capacity", "enrolled_count", "available_seats"))
        );
    }

    private static Map<String, Object> envelope(
            String reportType,
            String title,
            String subtitle,
            Map<String, Object> sessionUser,
            List<Map<String, Object>> metadata,
            List<Map<String, Object>> metrics,
            List<String> keys,
            List<String> headers,
            List<Map<String, Object>> rows
    ) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("reportType", reportType);
        out.put("title", title);
        out.put("subtitle", subtitle);
        out.put("generatedAt", TS_FMT.format(LocalDateTime.now()));
        out.put("generatedBy", Objects.toString(sessionUser.get("full_name"), "")
                + " (@" + Objects.toString(sessionUser.get("username"), "") + ")");
        out.put("role", Objects.toString(sessionUser.get("role"), ""));
        out.put("metadata", metadata);
        out.put("metrics", metrics);
        out.put("keys", keys);
        out.put("headers", headers);
        out.put("rows", rows);
        return out;
    }

    // Project allowed keys and sort ascending by ID when an ID column is present
    private static List<Map<String, Object>> projectRows(List<Map<String, Object>> source, List<String> allowedKeys) {
        List<Map<String, Object>> out = new ArrayList<>(source.size());
        for (Map<String, Object> row : source) {
            Map<String, Object> projected = new LinkedHashMap<>();
            for (String k : allowedKeys) {
                Object val = row.get(k);
                if (val != null) {
                    projected.put(k, val);
                }
            }
            out.add(projected);
        }
        String idKey = findIdKey(allowedKeys);
        if (idKey != null) {
            out.sort((a, b) -> Integer.compare(num(a, idKey), num(b, idKey)));
        }
        return out;
    }

    private static String findIdKey(List<String> keys) {
        for (String candidate : List.of("course_id", "user_id", "enrollment_id", "id")) {
            if (keys.contains(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static Map<String, Object> kv(String label, String value) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", label);
        m.put("value", value == null ? "" : value);
        return m;
    }

    private static int num(Map<String, Object> m, String k) {
        Object o = m.get(k);
        if (o == null) {
            return 0;
        }
        return o instanceof Number n ? n.intValue() : Integer.parseInt(o.toString());
    }

    private static List<Map<String, Object>> toMapList(Object value) {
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
}
