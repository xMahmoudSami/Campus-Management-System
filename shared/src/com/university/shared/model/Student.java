package com.university.shared.model;

public record Student(
        int studentId,
        int userId,
        String department,
        int academicYear
) {}
