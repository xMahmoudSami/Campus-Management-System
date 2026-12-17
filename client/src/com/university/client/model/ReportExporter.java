package com.university.client.model;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfTemplate;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.Color;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Exports authorized report payloads to branded PDF documents (OpenPDF) and UTF-8 CSV files.
 */
public final class ReportExporter {
    private static final Color PRIMARY_GREEN = new Color(36, 72, 63);      // #24483F
    private static final Color ACCENT_EMERALD = new Color(53, 109, 92);    // #356D5C
    private static final Color SOFT_SAGE = new Color(244, 247, 243);       // #F4F7F3
    private static final Color ZEBRA_ROW = new Color(249, 251, 250);       // #F9FBFA
    private static final Color BORDER_GRAY = new Color(220, 228, 223);     // #DCE4DF
    private static final Color TEXT_DARK = new Color(30, 41, 36);          // #1E2924
    private static final Color TEXT_MUTED = new Color(91, 107, 99);        // #5B6B63

    private ReportExporter() {}

    // Export rows to a UTF-8 BOM CSV file using RFC 4180 escaping
    public static void exportCsv(
            Path target,
            List<String> keys,
            List<String> headers,
            List<Map<String, Object>> rows) throws IOException {
        if (target == null) {
            throw new IllegalArgumentException("Target file path is required.");
        }
        if (keys == null || keys.isEmpty() || headers == null || headers.size() != keys.size()) {
            throw new IllegalArgumentException("Report columns are invalid.");
        }
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("No report data available to export.");
        }

        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }

        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            writer.write('\uFEFF'); // UTF-8 BOM for Excel Unicode/Arabic compatibility
            writer.write(formatCsvRow(headers));
            writer.write("\r\n");
            for (Map<String, Object> row : rows) {
                List<String> values = new ArrayList<>(keys.size());
                for (String key : keys) {
                    values.add(row == null ? "" : Objects.toString(row.get(key), ""));
                }
                writer.write(formatCsvRow(values));
                writer.write("\r\n");
            }
        }
    }

    static String formatCsvRow(List<String> fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(escapeCsv(fields.get(i)));
        }
        return sb.toString();
    }

    static String escapeCsv(String value) {
        if (value == null) return "";
        boolean needsQuotes = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuotes) return value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    // Export report metadata, summary metrics, and repeating-header table to a branded PDF
    public static void exportPdf(
            Path target,
            Map<String, Object> reportData,
            List<Map<String, Object>> filteredRows) throws IOException {
        if (target == null) {
            throw new IllegalArgumentException("Target file path is required.");
        }
        if (reportData == null) {
            throw new IllegalArgumentException("Report data is required.");
        }
        List<String> keys = toStringList(reportData.get("keys"));
        List<String> headers = toStringList(reportData.get("headers"));
        List<Map<String, Object>> rows = filteredRows != null
                ? filteredRows
                : toMapList(reportData.get("rows"));

        if (keys == null || keys.isEmpty() || headers == null || headers.size() != keys.size()) {
            throw new IllegalArgumentException("Report columns are invalid.");
        }
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("No report data available to export.");
        }

        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }

        Rectangle pageSize = keys.size() > 5 ? PageSize.A4.rotate() : PageSize.A4;
        Document document = new Document(pageSize, 36, 36, 68, 48);

        FontBundle fonts = loadFonts();
        String title = Objects.toString(reportData.get("title"), "Campus Report");
        String subtitle = Objects.toString(reportData.get("subtitle"), "");
        String generatedAt = Objects.toString(reportData.get("generatedAt"), "");
        String generatedBy = Objects.toString(reportData.get("generatedBy"), "");
        String role = Objects.toString(reportData.get("role"), "");

        try (OutputStream out = Files.newOutputStream(target)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPageEvent(new HeaderFooterEvent(title, fonts));
            document.open();

            addTitleBanner(document, title, subtitle, generatedAt, generatedBy, role, fonts);

            List<Map<String, Object>> metadata = toMapList(reportData.get("metadata"));
            if (!metadata.isEmpty()) {
                addMetadataGrid(document, metadata, fonts);
            }

            List<Map<String, Object>> metrics = toMapList(reportData.get("metrics"));
            if (!metrics.isEmpty()) {
                addMetricsStrip(document, metrics, fonts);
            }

            addDataTable(document, keys, headers, rows, fonts);
            addClosingSummary(document, rows.size(), fonts);
            document.close();
        } catch (DocumentException e) {
            throw new IOException("Failed to generate PDF report: " + e.getMessage(), e);
        }
    }

    private static List<String> toStringList(Object value) {
        if (!(value instanceof List<?> raw)) {
            return List.of();
        }
        List<String> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            out.add(Objects.toString(item, ""));
        }
        return out;
    }

    private static List<Map<String, Object>> toMapList(Object value) {
        if (!(value instanceof List<?> raw)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            if (item instanceof Map<?, ?> m) {
                Map<String, Object> copy = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    copy.put(String.valueOf(e.getKey()), e.getValue());
                }
                out.add(copy);
            }
        }
        return out;
    }

    private static void addTitleBanner(
            Document document,
            String title,
            String subtitle,
            String generatedAt,
            String generatedBy,
            String role,
            FontBundle fonts) throws DocumentException {
        PdfPTable banner = new PdfPTable(1);
        banner.setWidthPercentage(100);
        banner.setSpacingAfter(12f);

        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(SOFT_SAGE);
        cell.setBorderColor(BORDER_GRAY);
        cell.setBorderWidth(0.75f);
        cell.setBorderColorLeft(PRIMARY_GREEN);
        cell.setBorderWidthLeft(4f);
        cell.setPaddingTop(12f);
        cell.setPaddingBottom(12f);
        cell.setPaddingLeft(14f);
        cell.setPaddingRight(14f);

        Paragraph titlePara = new Paragraph(title, fonts.title);
        titlePara.setSpacingAfter(4f);
        cell.addElement(titlePara);

        if (!subtitle.isBlank()) {
            Paragraph subPara = new Paragraph(subtitle, fonts.subtitle);
            subPara.setSpacingAfter(6f);
            cell.addElement(subPara);
        }

        StringBuilder metaLine = new StringBuilder();
        if (!generatedBy.isBlank()) {
            metaLine.append("Prepared for: ").append(generatedBy);
            if (!role.isBlank()) metaLine.append(" (").append(role).append(")");
        }
        if (!generatedAt.isBlank()) {
            if (!metaLine.isEmpty()) metaLine.append("   |   ");
            metaLine.append("Generated: ").append(generatedAt);
        }
        if (!metaLine.isEmpty()) {
            Paragraph metaPara = new Paragraph(metaLine.toString(), fonts.meta);
            cell.addElement(metaPara);
        }

        banner.addCell(cell);
        document.add(banner);
    }

    private static void addMetadataGrid(
            Document document,
            List<Map<String, Object>> metadata,
            FontBundle fonts) throws DocumentException {
        int pairsPerRow = 2;
        PdfPTable grid = new PdfPTable(pairsPerRow * 2);
        grid.setWidthPercentage(100);
        grid.setWidths(new float[]{18f, 32f, 18f, 32f});
        grid.setSpacingAfter(10f);

        for (Map<String, Object> item : metadata) {
            String label = Objects.toString(item.get("label"), "");
            String value = Objects.toString(item.get("value"), "");

            PdfPCell labelCell = new PdfPCell(new Phrase(label, fonts.metaBold));
            labelCell.setBackgroundColor(SOFT_SAGE);
            labelCell.setBorderColor(BORDER_GRAY);
            labelCell.setBorderWidth(0.5f);
            labelCell.setPadding(6f);
            grid.addCell(labelCell);

            PdfPCell valueCell = new PdfPCell(new Phrase(value, fonts.body));
            valueCell.setBackgroundColor(Color.WHITE);
            valueCell.setBorderColor(BORDER_GRAY);
            valueCell.setBorderWidth(0.5f);
            valueCell.setPadding(6f);
            applyDirection(valueCell, value);
            grid.addCell(valueCell);
        }

        if (metadata.size() % pairsPerRow != 0) {
            PdfPCell padLabel = new PdfPCell(new Phrase("", fonts.metaBold));
            padLabel.setBackgroundColor(SOFT_SAGE);
            padLabel.setBorderColor(BORDER_GRAY);
            padLabel.setBorderWidth(0.5f);
            grid.addCell(padLabel);

            PdfPCell padValue = new PdfPCell(new Phrase("", fonts.body));
            padValue.setBackgroundColor(Color.WHITE);
            padValue.setBorderColor(BORDER_GRAY);
            padValue.setBorderWidth(0.5f);
            grid.addCell(padValue);
        }

        document.add(grid);
    }

    private static void addMetricsStrip(
            Document document,
            List<Map<String, Object>> metrics,
            FontBundle fonts) throws DocumentException {
        int count = Math.min(metrics.size(), 6);
        PdfPTable strip = new PdfPTable(count);
        strip.setWidthPercentage(100);
        strip.setSpacingAfter(12f);

        for (int i = 0; i < count; i++) {
            Map<String, Object> m = metrics.get(i);
            String label = Objects.toString(m.get("label"), "");
            String value = Objects.toString(m.get("value"), "");

            PdfPCell card = new PdfPCell();
            card.setBackgroundColor(Color.WHITE);
            card.setBorderColor(BORDER_GRAY);
            card.setBorderWidth(0.75f);
            card.setBorderColorTop(ACCENT_EMERALD);
            card.setBorderWidthTop(2.2f);
            card.setPaddingTop(8f);
            card.setPaddingBottom(8f);
            card.setPaddingLeft(8f);
            card.setPaddingRight(8f);

            Paragraph valP = new Paragraph(value, fonts.metricValue);
            valP.setAlignment(Element.ALIGN_CENTER);
            valP.setSpacingAfter(2f);
            card.addElement(valP);

            Paragraph lblP = new Paragraph(label, fonts.metricLabel);
            lblP.setAlignment(Element.ALIGN_CENTER);
            card.addElement(lblP);

            strip.addCell(card);
        }
        document.add(strip);
    }

    private static void addDataTable(
            Document document,
            List<String> keys,
            List<String> headers,
            List<Map<String, Object>> rows,
            FontBundle fonts) throws DocumentException {
        PdfPTable table = new PdfPTable(keys.size());
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        table.setSplitLate(false);
        table.setSplitRows(true);
        table.setSpacingAfter(10f);

        float[] widths = computeColumnWidths(keys, headers, rows);
        table.setWidths(widths);

        for (String header : headers) {
            PdfPCell th = new PdfPCell(new Phrase(header, fonts.tableHeader));
            th.setBackgroundColor(PRIMARY_GREEN);
            th.setBorderColor(PRIMARY_GREEN);
            th.setBorderWidth(0.5f);
            th.setPaddingTop(7f);
            th.setPaddingBottom(7f);
            th.setPaddingLeft(6f);
            th.setPaddingRight(6f);
            th.setHorizontalAlignment(Element.ALIGN_CENTER);
            th.setVerticalAlignment(Element.ALIGN_MIDDLE);
            table.addCell(th);
        }

        for (int r = 0; r < rows.size(); r++) {
            Map<String, Object> row = rows.get(r);
            Color bg = (r % 2 == 0) ? Color.WHITE : ZEBRA_ROW;
            for (String key : keys) {
                Object rawVal = row == null ? null : row.get(key);
                String text = Objects.toString(rawVal, "");
                PdfPCell td = new PdfPCell(new Phrase(text, fonts.tableBody));
                td.setBackgroundColor(bg);
                td.setBorderColor(BORDER_GRAY);
                td.setBorderWidth(0.5f);
                td.setPaddingTop(5.5f);
                td.setPaddingBottom(5.5f);
                td.setPaddingLeft(6f);
                td.setPaddingRight(6f);
                td.setHorizontalAlignment(isNumericCell(key, rawVal) ? Element.ALIGN_CENTER : Element.ALIGN_LEFT);
                td.setVerticalAlignment(Element.ALIGN_MIDDLE);
                td.setNoWrap(false);
                applyDirection(td, text);
                table.addCell(td);
            }
        }

        document.add(table);
    }

    private static void addClosingSummary(Document document, int rowCount, FontBundle fonts) throws DocumentException {
        Paragraph footer = new Paragraph(
                "End of Report  •  Total Records Included: " + rowCount,
                fonts.meta);
        footer.setAlignment(Element.ALIGN_RIGHT);
        footer.setSpacingBefore(4f);
        document.add(footer);
    }

    private static float[] computeColumnWidths(
            List<String> keys,
            List<String> headers,
            List<Map<String, Object>> rows) {
        float[] weights = new float[keys.size()];
        int sampleLimit = Math.min(rows.size(), 40);
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            int maxLen = headers.get(i) != null ? headers.get(i).length() : 6;
            for (int r = 0; r < sampleLimit; r++) {
                Map<String, Object> row = rows.get(r);
                if (row != null) {
                    String val = Objects.toString(row.get(key), "");
                    maxLen = Math.max(maxLen, Math.min(val.length(), 42));
                }
            }
            if (key.endsWith("_id") || key.equals("id") || key.equals("score") || key.equals("letter_grade")) {
                weights[i] = Math.max(7f, Math.min(maxLen + 3f, 12f));
            } else {
                weights[i] = Math.max(10f, Math.min(maxLen + 4f, 34f));
            }
        }
        return weights;
    }

    private static boolean isNumericCell(String key, Object val) {
        if (val instanceof Number) {
            return true;
        }
        return key != null && (key.equals("id")
                || key.endsWith("_id")
                || key.equals("capacity")
                || key.equals("enrolled")
                || key.equals("enrolled_count")
                || key.equals("available_seats")
                || key.equals("seats_available")
                || key.equals("academic_year")
                || key.equals("score")
                || key.equals("total_users")
                || key.equals("active_connections"));
    }

    private static void applyDirection(PdfPCell cell, String text) {
        if (containsArabic(text)) {
            cell.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
        }
    }

    private static boolean containsArabic(String text) {
        if (text == null || text.isEmpty()) return false;
        for (int i = 0; i < text.length(); i++) {
            Character.UnicodeBlock block = Character.UnicodeBlock.of(text.charAt(i));
            if (block == Character.UnicodeBlock.ARABIC
                    || block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A
                    || block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B) {
                return true;
            }
        }
        return false;
    }

    // Load embedded Unicode TTF fonts (supporting Latin & Arabic) with Helvetica fallback
    private static FontBundle loadFonts() {
        BaseFont regular = tryLoadUnicodeFont(
                "C:\\Windows\\Fonts\\arial.ttf",
                "C:\\Windows\\Fonts\\tahoma.ttf",
                "C:\\Windows\\Fonts\\segoeui.ttf",
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
        );
        BaseFont bold = tryLoadUnicodeFont(
                "C:\\Windows\\Fonts\\arialbd.ttf",
                "C:\\Windows\\Fonts\\tahomabd.ttf",
                "C:\\Windows\\Fonts\\segoeuib.ttf",
                "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
        );
        try {
            if (regular == null) {
                regular = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            }
            if (bold == null) {
                bold = regular.isEmbedded()
                        ? regular
                        : BaseFont.createFont(BaseFont.HELVETICA_BOLD, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            }
        } catch (DocumentException | IOException ignored) {
            throw new IllegalStateException("Unable to initialize PDF fonts.");
        }
        return new FontBundle(regular, bold);
    }

    private static BaseFont tryLoadUnicodeFont(String... candidates) {
        for (String path : candidates) {
            if (path == null) continue;
            try {
                Path p = Path.of(path);
                if (Files.isRegularFile(p)) {
                    return BaseFont.createFont(p.toAbsolutePath().toString(), BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
                }
            } catch (DocumentException | IOException ignored) {
                // try next candidate
            }
        }
        return null;
    }

    private static final class FontBundle {
        final Font headerBrand;
        final Font headerTitle;
        final Font footer;
        final Font title;
        final Font subtitle;
        final Font meta;
        final Font metaBold;
        final Font body;
        final Font metricValue;
        final Font metricLabel;
        final Font tableHeader;
        final Font tableBody;

        FontBundle(BaseFont regular, BaseFont bold) {
            this.headerBrand = new Font(bold, 8.5f, Font.NORMAL, PRIMARY_GREEN);
            this.headerTitle = new Font(regular, 8.5f, Font.NORMAL, TEXT_MUTED);
            this.footer = new Font(regular, 8f, Font.NORMAL, TEXT_MUTED);
            this.title = new Font(bold, 16f, Font.NORMAL, PRIMARY_GREEN);
            this.subtitle = new Font(regular, 9.5f, Font.NORMAL, TEXT_MUTED);
            this.meta = new Font(regular, 8.5f, Font.NORMAL, TEXT_MUTED);
            this.metaBold = new Font(bold, 8.5f, Font.NORMAL, PRIMARY_GREEN);
            this.body = new Font(regular, 8.5f, Font.NORMAL, TEXT_DARK);
            this.metricValue = new Font(bold, 13f, Font.NORMAL, PRIMARY_GREEN);
            this.metricLabel = new Font(regular, 8f, Font.NORMAL, TEXT_MUTED);
            this.tableHeader = new Font(bold, 8.5f, Font.NORMAL, Color.WHITE);
            this.tableBody = new Font(regular, 8.2f, Font.NORMAL, TEXT_DARK);
        }
    }

    // Draws running Campus header and Page X of Y footer on every PDF page
    private static final class HeaderFooterEvent extends PdfPageEventHelper {
        private final String reportTitle;
        private final FontBundle fonts;
        private PdfTemplate totalPages;

        HeaderFooterEvent(String reportTitle, FontBundle fonts) {
            this.reportTitle = reportTitle;
            this.fonts = fonts;
        }

        @Override
        public void onOpenDocument(PdfWriter writer, Document document) {
            totalPages = writer.getDirectContent().createTemplate(40, 14);
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            float left = document.left();
            float right = document.right();
            float top = document.top() + 18f;
            float bottom = document.bottom() - 20f;

            // Top brand bar
            cb.saveState();
            cb.setColorFill(PRIMARY_GREEN);
            cb.rectangle(left, top + 16f, right - left, 2.5f);
            cb.fill();
            cb.restoreState();

            ColumnText.showTextAligned(cb, Element.ALIGN_LEFT,
                    new Phrase("CAMPUS  |  Smart University Management System", fonts.headerBrand),
                    left, top + 4f, 0);
            ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT,
                    new Phrase(reportTitle, fonts.headerTitle),
                    right, top + 4f, 0);

            cb.saveState();
            cb.setColorStroke(BORDER_GRAY);
            cb.setLineWidth(0.6f);
            cb.moveTo(left, top - 2f);
            cb.lineTo(right, top - 2f);
            cb.moveTo(left, bottom + 12f);
            cb.lineTo(right, bottom + 12f);
            cb.stroke();
            cb.restoreState();

            ColumnText.showTextAligned(cb, Element.ALIGN_LEFT,
                    new Phrase("Official Academic & Administrative Report", fonts.footer),
                    left, bottom, 0);

            String pageLabel = "Page " + writer.getPageNumber() + " of ";
            float labelWidth = fonts.footer.getCalculatedBaseFont(false).getWidthPoint(pageLabel, fonts.footer.getSize());
            float numWidth = 14f;
            ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT,
                    new Phrase(pageLabel, fonts.footer),
                    right - numWidth, bottom, 0);
            cb.addTemplate(totalPages, right - numWidth + 2f, bottom);
            if (labelWidth < 0) {
                cb.addTemplate(totalPages, right - 14f, bottom);
            }
        }

        @Override
        public void onCloseDocument(PdfWriter writer, Document document) {
            ColumnText.showTextAligned(totalPages, Element.ALIGN_LEFT,
                    new Phrase(String.valueOf(writer.getPageNumber() - 1), fonts.footer),
                    0, 0, 0);
        }
    }
}
