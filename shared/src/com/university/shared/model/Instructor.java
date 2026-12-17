package com.university.shared.model;

// Shared instructor profile DTO
public record Instructor(
        int instructorId,
        int userId,
        String department
) {}
