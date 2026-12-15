package com.university.shared.protocol;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/** A response sent from the application server to a client. */
public final class Response {
    public enum Status { SUCCESS, ERROR }

    private final Status status;
    private final String message;
    private final Map<String, String> data;

    public Response(Status status, String message, Map<String, String> data) {
        this.status = status;
        this.message = message == null ? "" : message;
        this.data = data == null ? Map.of() : Map.copyOf(data);
    }

    public static Response success(String message) { return new Response(Status.SUCCESS, message, Map.of()); }
    public static Response success(String message, Map<String, String> data) { return new Response(Status.SUCCESS, message, data); }
    public static Response error(String message) { return new Response(Status.ERROR, message, Map.of()); }
    public Status getStatus() { return status; }
    public String getMessage() { return message; }
    public Map<String, String> getData() { return data; }
    public boolean isSuccess() { return status == Status.SUCCESS; }

    public String encode() {
        StringBuilder out = new StringBuilder(status.name()).append('|').append(b64(message));
        data.forEach((key, value) -> out.append('|').append(b64(key)).append('=').append(b64(value)));
        return out.toString();
    }

    public static Response decode(String wire) {
        String[] parts = wire.split("\\|", -1);
        if (parts.length < 2) throw new IllegalArgumentException("Malformed response");
        Status status = Status.valueOf(parts[0]);
        String message = unb64(parts[1]);
        Map<String, String> data = new LinkedHashMap<>();
        for (int i = 2; i < parts.length; i++) {
            int separator = parts[i].indexOf('=');
            if (separator < 0) throw new IllegalArgumentException("Malformed response data field");
            data.put(unb64(parts[i].substring(0, separator)), unb64(parts[i].substring(separator + 1)));
        }
        return new Response(status, message, data);
    }

    private static String b64(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    private static String unb64(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
