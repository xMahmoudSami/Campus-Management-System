package com.university.shared.model;

public record User(
        int userId,
        String username,
        String fullName,
        String email,
        String role
) {}
