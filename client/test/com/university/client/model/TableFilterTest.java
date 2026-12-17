package com.university.client.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TableFilterTest {
    private final List<Map<String, Object>> sampleCourses = List.of(
            Map.of(
                    "course_name", "Data Structures & Algorithms",
                    "description", "Trees and graphs",
                    "schedule", "Sun/Tue 10:00",
                    "instructor_name", "Dr. Omar Farouk",
                    "department", "Computer Science",
                    "seats_available", 1,
                    "capacity", 3,
                    "enrolled_count", 2
            ),
            Map.of(
                    "course_name", "Database Systems",
                    "description", "SQL and transactions",
                    "schedule", "Mon/Wed 12:00",
                    "instructor_name", "Dr. Omar Farouk",
                    "department", "Computer Science",
                    "seats_available", 0,
                    "capacity", 30,
                    "enrolled_count", 30
            ),
            Map.of(
                    "course_name", "Linear Algebra",
                    "description", "Matrices and eigenvalues",
                    "schedule", "Thu 09:00",
                    "department", "Information System",
                    "capacity", 25,
                    "enrolled_count", 10
            )
    );

    @Test
    void matchesCombinedKeywordDepartmentInstructorAndAvailability() {
        List<Map<String, Object>> matched = sampleCourses.stream()
                .filter(r -> TableFilter.matchesKeyword(r, "trees", "course_name", "description", "schedule", "instructor_name"))
                .filter(r -> TableFilter.matchesExactOrAll(r, "department", "Computer Science"))
                .filter(r -> TableFilter.matchesExactOrAll(r, "instructor_name", "Dr. Omar Farouk"))
                .filter(r -> TableFilter.matchesAvailability(r, "seats_available", "capacity", "enrolled_count", TableFilter.AVAILABLE_ONLY))
                .toList();

        assertEquals(1, matched.size());
        assertEquals("Data Structures & Algorithms", matched.get(0).get("course_name"));
    }

    @Test
    void matchesFullOnlyAndFallbackCapacityCalculation() {
        List<Map<String, Object>> full = sampleCourses.stream()
                .filter(r -> TableFilter.matchesAvailability(r, "seats_available", "capacity", "enrolled_count", TableFilter.FULL_ONLY))
                .toList();
        assertEquals(1, full.size());
        assertEquals("Database Systems", full.get(0).get("course_name"));

        // Linear Algebra has no seats_available key; falls back to capacity (25) - enrolled_count (10) = 15 > 0.
        assertTrue(TableFilter.matchesAvailability(sampleCourses.get(2), "seats_available", "capacity", "enrolled_count", TableFilter.AVAILABLE_ONLY));
    }

    @Test
    void matchesUnassignedAndExtractsSortedDistinctOptions() {
        List<String> instructors = TableFilter.distinctOptions(sampleCourses, "instructor_name", true);
        assertEquals(List.of(TableFilter.ALL, "Dr. Omar Farouk", TableFilter.UNASSIGNED), instructors);

        List<Map<String, Object>> unassigned = sampleCourses.stream()
                .filter(r -> TableFilter.matchesExactOrAll(r, "instructor_name", TableFilter.UNASSIGNED))
                .toList();
        assertEquals(1, unassigned.size());
        assertEquals("Linear Algebra", unassigned.get(0).get("course_name"));
    }

    @Test
    void matchesGradeStatusAndHandlesEdgeCases() {
        Map<String, Object> graded = Map.of("course_name", "DSA", "grade", "A");
        Map<String, Object> pending = Map.of("course_name", "DB");

        assertTrue(TableFilter.matchesGradeStatus(graded, "grade", TableFilter.GRADED_ONLY));
        assertFalse(TableFilter.matchesGradeStatus(graded, "grade", TableFilter.PENDING_ONLY));
        assertTrue(TableFilter.matchesGradeStatus(pending, "grade", TableFilter.PENDING_ONLY));
        assertTrue(TableFilter.matchesGradeStatus(pending, "grade", TableFilter.ALL));

        assertFalse(TableFilter.matchesKeyword(null, "anything", "course_name"));
        assertTrue(TableFilter.matchesKeyword(graded, "   ", "course_name"));
        assertFalse(TableFilter.matchesKeyword(graded, "nonexistent", "course_name"));
    }
}
