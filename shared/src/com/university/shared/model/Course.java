package com.university.shared.model;

// Shared course catalog DTO
public record Course(
        int courseId,
        String courseName,
        String description,
        String schedule,
        int capacity,
        int enrolledCount,
        Integer instructorId,
        String instructorName,
        String department
) {}
