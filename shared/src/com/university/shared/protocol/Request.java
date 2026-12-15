package com.university.shared.protocol;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** A request sent from a client to the application server. */
public final class Request {
    private final ActionType action;
    private final String userId;
    private final Map<String, String> payload;

    public Request(ActionType action, String userId, Map<String, String> payload) {
        this.action = Objects.requireNonNull(action, "action");
        this.userId = userId == null ? "" : userId;
        this.payload = payload == null ? Map.of() : Map.copyOf(payload);
    }

    public ActionType getAction() { return action; }
    public String getUserId() { return userId; }
    public Map<String, String> getPayload() { return payload; }
    public String get(String key) { return payload.get(key); }

    /** URL-safe Base64 fields avoid delimiter/escaping ambiguity; no JSON library is required. */
    public String encode() {
        StringBuilder out = new StringBuilder(action.name()).append('|').append(b64(userId));
        payload.forEach((key, value) -> out.append('|').append(b64(key)).append('=').append(b64(value)));
        return out.toString();
    }

    public static Request decode(String wire) {
        String[] parts = wire.split("\\|", -1);
        if (parts.length < 2) throw new IllegalArgumentException("Malformed request");
        ActionType action = ActionType.valueOf(parts[0]);
        String userId = unb64(parts[1]);
        Map<String, String> payload = new LinkedHashMap<>();
        for (int i = 2; i < parts.length; i++) {
            int separator = parts[i].indexOf('=');
            if (separator < 0) throw new IllegalArgumentException("Malformed payload field");
            payload.put(unb64(parts[i].substring(0, separator)), unb64(parts[i].substring(separator + 1)));
        }
        return new Request(action, userId, payload);
    }

    private static String b64(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    private static String unb64(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
