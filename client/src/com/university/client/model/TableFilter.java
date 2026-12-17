package com.university.client.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pure filtering and option-extraction helpers used by client TableViews.
 */
public final class TableFilter {
    public static final String ALL = "All";
    public static final String AVAILABLE_ONLY = "Available seats only";
    public static final String FULL_ONLY = "Full courses only";
    public static final String GRADED_ONLY = "Graded only";
    public static final String PENDING_ONLY = "Pending grade";
    public static final String UNASSIGNED = "Unassigned";

    private TableFilter() {}

    // Return true if any specified field contains the case-insensitive keyword
    public static boolean matchesKeyword(Map<String, Object> row, String keyword, String... keys) {
        if (row == null) {
            return false;
        }
        if (keyword == null || keyword.isBlank()) {
            return true;
        }
        String needle = keyword.trim().toLowerCase(Locale.ROOT);
        for (String key : keys) {
            String value = Objects.toString(row.get(key), "").toLowerCase(Locale.ROOT);
            if (value.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    // Return true when the row field matches the selected dropdown option (or All)
    public static boolean matchesExactOrAll(Map<String, Object> row, String key, String selected) {
        if (selected == null || selected.isBlank() || ALL.equals(selected)) {
            return true;
        }
        String actual = Objects.toString(row.get(key), "").trim();
        if (UNASSIGNED.equals(selected)) {
            return actual.isEmpty();
        }
        return actual.equalsIgnoreCase(selected.trim());
    }

    // Filter courses by available-seats or full status
    public static boolean matchesAvailability(
            Map<String, Object> row,
            String seatsKey,
            String capacityKey,
            String enrolledKey,
            String mode
    ) {
        if (mode == null || mode.isBlank() || ALL.equals(mode)) {
            return true;
        }
        int seats = computeAvailableSeats(row, seatsKey, capacityKey, enrolledKey);
        if (AVAILABLE_ONLY.equals(mode)) {
            return seats > 0;
        }
        if (FULL_ONLY.equals(mode)) {
            return seats <= 0;
        }
        return true;
    }

    public static boolean matchesGradeStatus(Map<String, Object> row, String gradeKey, String mode) {
        if (mode == null || mode.isBlank() || ALL.equals(mode)) {
            return true;
        }
        String grade = Objects.toString(row.get(gradeKey), "").trim();
        if (GRADED_ONLY.equals(mode)) {
            return !grade.isEmpty();
        }
        if (PENDING_ONLY.equals(mode)) {
            return grade.isEmpty();
        }
        return true;
    }

    public static List<String> distinctOptions(List<Map<String, Object>> rows, String key, boolean includeUnassigned) {
        Set<String> values = new LinkedHashSet<>();
        boolean hasEmpty = false;
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                String value = Objects.toString(row.get(key), "").trim();
                if (value.isEmpty()) {
                    hasEmpty = true;
                } else {
                    values.add(value);
                }
            }
        }
        List<String> sorted = new ArrayList<>(values);
        sorted.sort(String.CASE_INSENSITIVE_ORDER);
        List<String> options = new ArrayList<>(sorted.size() + 2);
        options.add(ALL);
        options.addAll(sorted);
        if (includeUnassigned && hasEmpty) {
            options.add(UNASSIGNED);
        }
        return options;
    }

    private static int computeAvailableSeats(
            Map<String, Object> row,
            String seatsKey,
            String capacityKey,
            String enrolledKey
    ) {
        if (seatsKey != null && row.get(seatsKey) != null) {
            return toInt(row.get(seatsKey));
        }
        return toInt(row.get(capacityKey)) - toInt(row.get(enrolledKey));
    }

    private static int toInt(Object value) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        if (value == null) {
            return 0;
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
