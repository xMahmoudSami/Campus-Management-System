package com.university.shared.model;

// Shared user account DTO
public record User(
        int userId,
        String username,
        String fullName,
        String email,
        String role
) {}
