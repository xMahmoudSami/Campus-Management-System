package com.university.shared.model;

// Shared published grade DTO
public record Grade(
        int gradeId,
        int enrollmentId,
        String grade,
        String remarks
) {}
