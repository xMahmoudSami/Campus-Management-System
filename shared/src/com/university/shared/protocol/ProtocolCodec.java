package com.university.shared.protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// JSON-based codec for serializing Request/Response objects over ProtocolIO frames
public final class ProtocolCodec {
    private ProtocolCodec() {}

    // Encode value as JSON and write as a length-prefixed frame
    public static void write(DataOutputStream out, Object value) throws IOException {
        ProtocolIO.write(out, encode(value));
    }

    // Read a length-prefixed JSON frame and reconstruct Request or Response
    public static <T> T read(DataInputStream in, Class<T> type) throws IOException {
        Object parsed = new Parser(ProtocolIO.read(in)).parse();
        Map<String, Object> m = toMap(parsed);
        if (type == Request.class) {
            return type.cast(new Request(
                    ActionType.valueOf(String.valueOf(m.get("action"))),
                    ((Number) m.getOrDefault("userId", 0)).intValue(),
                    m.get("token") == null ? null : String.valueOf(m.get("token")),
                    toMap(m.get("payload"))
            ));
        }
        if (type == Response.class) {
            return type.cast(new Response(
                    Boolean.TRUE.equals(m.get("success")),
                    String.valueOf(m.get("message")),
                    m.get("data")
            ));
        }
        throw new IOException("Unsupported protocol type: " + type);
    }

    private static Map<String, Object> toMap(Object value) throws IOException {
        if (value == null) {
            return null;
        }
        if (!(value instanceof Map<?, ?> raw)) {
            throw new IOException("Expected object payload, got " + value.getClass().getSimpleName());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            out.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return out;
    }

    // Recursively serialize Java primitives, records, maps, and lists to JSON
    private static String encode(Object x) {
        if (x == null) {
            return "null";
        }
        if (x instanceof String || x instanceof Character || x instanceof Enum<?>) {
            return quote(x.toString());
        }
        if (x instanceof Number || x instanceof Boolean) {
            return x.toString();
        }
        if (x instanceof Request r) {
            return "{\"action\":" + quote(r.action().name())
                    + ",\"userId\":" + r.userId()
                    + ",\"token\":" + encode(r.token())
                    + ",\"payload\":" + encode(r.payload()) + "}";
        }
        if (x instanceof Response r) {
            return "{\"success\":" + r.success()
                    + ",\"message\":" + quote(r.message())
                    + ",\"data\":" + encode(r.data()) + "}";
        }
        if (x instanceof Map<?, ?> m) {
            StringBuilder b = new StringBuilder("{");
            for (var e : m.entrySet()) {
                if (b.length() > 1) {
                    b.append(',');
                }
                b.append(quote(e.getKey().toString())).append(':').append(encode(e.getValue()));
            }
            return b.append('}').toString();
        }
        if (x instanceof Iterable<?> a) {
            StringBuilder b = new StringBuilder("[");
            for (Object v : a) {
                if (b.length() > 1) {
                    b.append(',');
                }
                b.append(encode(v));
            }
            return b.append(']').toString();
        }
        return quote(x.toString());
    }

    private static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 32) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
                }
            }
        }
        return b.append('"').toString();
    }

    private static final class Parser {
        private final String s;
        private int i;

        Parser(String s) {
            this.s = s;
        }

        Object parse() throws IOException {
            Object x = value();
            space();
            if (i != s.length()) {
                throw new IOException("Trailing JSON data");
            }
            return x;
        }

        private Object value() throws IOException {
            space();
            if (i >= s.length()) {
                throw new IOException("Empty JSON frame");
            }
            char c = s.charAt(i);
            if (c == '"') {
                return string();
            }
            if (c == '{') {
                return object();
            }
            if (c == '[') {
                return array();
            }
            if (s.startsWith("true", i)) {
                i += 4;
                return true;
            }
            if (s.startsWith("false", i)) {
                i += 5;
                return false;
            }
            if (s.startsWith("null", i)) {
                i += 4;
                return null;
            }
            return number();
        }

        private Map<String, Object> object() throws IOException {
            i++;
            Map<String, Object> m = new LinkedHashMap<>();
            space();
            if (take('}')) {
                return m;
            }
            do {
                space();
                String k = string();
                space();
                need(':');
                m.put(k, value());
                space();
                if (take('}')) {
                    return m;
                }
                need(',');
            } while (true);
        }

        private List<Object> array() throws IOException {
            i++;
            List<Object> a = new ArrayList<>();
            space();
            if (take(']')) {
                return a;
            }
            do {
                a.add(value());
                space();
                if (take(']')) {
                    return a;
                }
                need(',');
            } while (true);
        }

        private String string() throws IOException {
            need('"');
            StringBuilder b = new StringBuilder();
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') {
                    return b.toString();
                }
                if (c == '\\') {
                    if (i >= s.length()) {
                        break;
                    }
                    char e = s.charAt(i++);
                    switch (e) {
                        case '"', '\\', '/' -> b.append(e);
                        case 'b' -> b.append('\b');
                        case 'f' -> b.append('\f');
                        case 'n' -> b.append('\n');
                        case 'r' -> b.append('\r');
                        case 't' -> b.append('\t');
                        case 'u' -> {
                            if (i + 4 > s.length()) {
                                throw new IOException("Invalid unicode escape");
                            }
                            b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                        }
                        default -> throw new IOException("Invalid escape");
                    }
                } else {
                    b.append(c);
                }
            }
            throw new IOException("Unterminated string");
        }

        private Number number() throws IOException {
            int st = i;
            while (i < s.length() && "-+0123456789.eE".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
            try {
                String n = s.substring(st, i);
                if (n.contains(".") || n.contains("e") || n.contains("E")) {
                    return Double.valueOf(n);
                }
                return Long.valueOf(n);
            } catch (NumberFormatException e) {
                throw new IOException("Invalid number", e);
            }
        }

        private void space() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        private boolean take(char c) {
            if (i < s.length() && s.charAt(i) == c) {
                i++;
                return true;
            }
            return false;
        }

        private void need(char c) throws IOException {
            space();
            if (!take(c)) {
                throw new IOException("Expected " + c);
            }
        }
    }
}
