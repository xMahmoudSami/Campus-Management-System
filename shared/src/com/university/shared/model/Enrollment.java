package com.university.shared.model;

public record Enrollment(
        int enrollmentId,
        int studentId,
        int courseId,
        String enrollmentDate,
        String status
) {}
