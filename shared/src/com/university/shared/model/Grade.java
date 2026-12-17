package com.university.shared.model;

public record Grade(
        int gradeId,
        int enrollmentId,
        String grade,
        String remarks
) {}
