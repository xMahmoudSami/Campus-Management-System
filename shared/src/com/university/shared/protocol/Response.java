package com.university.shared.protocol;

// Immutable server-to-client response envelope
public record Response(boolean success, String message, Object data) {
    // Builds a successful response with optional payload data
    public static Response ok(String message, Object data) {
        return new Response(true, message, data);
    }

    // Builds an error response with a user-facing message
    public static Response error(String message) {
        return new Response(false, message, null);
    }
}
