package com.university.shared.model;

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
