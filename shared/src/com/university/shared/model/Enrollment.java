package com.university.shared.model;

// Shared course enrollment DTO
public record Enrollment(
        int enrollmentId,
        int studentId,
        int courseId,
        String enrollmentDate,
        String status
) {}
