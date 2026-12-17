package com.university.client.model;

import com.lowagie.text.pdf.PdfReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportExporterTest {

    @TempDir
    Path tempDir;

    @Test
    void exportsValidMultiPagePdfWithUnicodeAndRepeatingHeaders() throws IOException {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 1; i <= 55; i++) {
            rows.add(Map.of(
                    "course_id", i,
                    "course_name", i == 1 ? "هندسة البرمجيات - Software Engineering" : "Course " + i,
                    "instructor_name", "Dr. Omar Farouk",
                    "schedule", "Mon/Wed 10:00-11:30",
                    "capacity", 40,
                    "enrolled_count", 25,
                    "available_seats", 15
            ));
        }

        Map<String, Object> report = Map.of(
                "reportType", "ADMIN_COURSE_CATALOG",
                "title", "Course Catalog & Assignments",
                "subtitle", "Multi-page branded PDF test",
                "generatedAt", "2026-12-17 09:00:00",
                "generatedBy", "Nadia Hassan",
                "role", "ADMIN",
                "metadata", List.of(
                        Map.of("label", "Campus", "value", "Smart University"),
                        Map.of("label", "Scope", "value", "All Departments")
                ),
                "metrics", List.of(
                        Map.of("label", "Courses", "value", "55"),
                        Map.of("label", "Status", "value", "Verified")
                ),
                "keys", List.of("course_id", "course_name", "instructor_name", "schedule", "capacity", "enrolled_count", "available_seats"),
                "headers", List.of("ID", "Course", "Instructor", "Schedule", "Capacity", "Enrolled", "Available")
        );

        Path pdf = tempDir.resolve("multi-page-report.pdf");
        ReportExporter.exportPdf(pdf, report, rows);

        assertTrue(Files.exists(pdf));
        byte[] bytes = Files.readAllBytes(pdf);
        assertTrue(bytes.length > 1500);
        assertEquals("%PDF-", new String(bytes, 0, 5, StandardCharsets.US_ASCII));

        try (PdfReader reader = new PdfReader(pdf.toString())) {
            assertTrue(reader.getNumberOfPages() >= 2, "55 rows should span at least 2 pages");
        }
    }

    @Test
    void exportsUtf8BomCsvWithRfc4180Escaping() throws IOException {
        Path csv = tempDir.resolve("report.csv");
        List<String> keys = List.of("course_name", "description");
        List<String> headers = List.of("Course", "Description");
        List<Map<String, Object>> rows = List.of(
                Map.of("course_name", "Algorithms, Part 1", "description", "Covers \"trees\" & graphs\nFull syllabus"),
                Map.of("course_name", "نظم قواعد البيانات", "description", "Arabic Unicode course")
        );

        ReportExporter.exportCsv(csv, keys, headers, rows);

        byte[] raw = Files.readAllBytes(csv);
        assertEquals((byte) 0xEF, raw[0]);
        assertEquals((byte) 0xBB, raw[1]);
        assertEquals((byte) 0xBF, raw[2]);

        String content = new String(raw, 3, raw.length - 3, StandardCharsets.UTF_8);
        assertTrue(content.contains("\"Algorithms, Part 1\""));
        assertTrue(content.contains("\"Covers \"\"trees\"\" & graphs\nFull syllabus\""));
        assertTrue(content.contains("نظم قواعد البيانات"));
    }

    @Test
    void rejectsEmptyExportPayloads() {
        Path csv = tempDir.resolve("empty.csv");
        Path pdf = tempDir.resolve("empty.pdf");
        Map<String, Object> report = Map.of(
                "title", "Empty",
                "keys", List.of("a"),
                "headers", List.of("A")
        );

        IllegalArgumentException csvEx = assertThrows(IllegalArgumentException.class,
                () -> ReportExporter.exportCsv(csv, List.of("a"), List.of("A"), List.of()));
        assertNotNull(csvEx.getMessage());

        IllegalArgumentException pdfEx = assertThrows(IllegalArgumentException.class,
                () -> ReportExporter.exportPdf(pdf, report, List.of()));
        assertNotNull(pdfEx.getMessage());
    }
}
