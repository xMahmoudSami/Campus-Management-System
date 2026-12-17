package com.university.shared.model;

// Shared student profile DTO
public record Student(
        int studentId,
        int userId,
        String department,
        int academicYear
) {}
