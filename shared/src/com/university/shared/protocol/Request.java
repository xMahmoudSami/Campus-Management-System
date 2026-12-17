package com.university.shared.protocol;

import java.util.Map;

// Immutable client-to-server request envelope
public record Request(ActionType action, int userId, String token, Map<String, Object> payload) {
    // Ensure payload is always a non-null immutable map
    public Request {
        payload = payload == null ? Map.of() : Map.copyOf(payload);
    }

    // Convenience factory for unauthenticated requests (e.g. LOGIN)
    public static Request of(ActionType action, int userId, Map<String, Object> payload) {
        return new Request(action, userId, null, payload);
    }
}
