package com.university.server.service;

import java.sql.SQLException;

/** Shared validation for course capacity changes. */
public final class CourseCapacityPolicy {
    private CourseCapacityPolicy() {}

    // Ensure capacity is positive and not below current active enrollments
    public static void ensureCapacityCanBeSet(int capacity, int activeEnrollments) throws SQLException {
        if (capacity < 1) throw new SQLException("Course capacity must be positive");
        if (capacity < activeEnrollments) {
            throw new SQLException("Capacity cannot be lower than the " + activeEnrollments + " active enrollments");
        }
    }
}
