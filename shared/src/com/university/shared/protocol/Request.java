package com.university.shared.protocol;

import java.util.Map;

public record Request(ActionType action, int userId, String token, Map<String, Object> payload) {
    public Request {
        payload = payload == null ? Map.of() : Map.copyOf(payload);
    }

    public static Request of(ActionType action, int userId, Map<String, Object> payload) {
        return new Request(action, userId, null, payload);
    }
}
