package com.cleancheck.report;

import com.cleancheck.analysis.Warning;
import com.cleancheck.application.AnalysisResult;
import com.cleancheck.quality.QualityScore;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;
/**
 * Writes the analysis as a real PDF file (A4) using the OpenPDF library.
 *
 * <p>Usage: {@code PdfReportExporter.write(result, Path.of("report.pdf"))}. The file contains a
 * title block, a summary table, the most frequent rules and the full list of findings.
 */
public final class PdfReportExporter {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Color INK = Color.decode("#0F172A");
    private static final Color MUTED = Color.decode("#64748B");
    private static final Color HEADER_BG = Color.decode("#E2E8F0");
    private static final Color CRITICAL = Color.decode("#B91C1C");
    private static final Color WARNING = Color.decode("#B45309");
    private static final Color INFO = Color.decode("#1D4ED8");

    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 24, INK);
    private static final Font SUBTITLE = FontFactory.getFont(FontFactory.HELVETICA, 12, MUTED);
    private static final Font HEADING = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, INK);
    private static final Font LABEL = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, INK);
    private static final Font BODY = FontFactory.getFont(FontFactory.HELVETICA, 9, INK);
    private static final Font FOOTER = FontFactory.getFont(FontFactory.HELVETICA, 8, MUTED);

    private PdfReportExporter() {
    }

    public static Path write(AnalysisResult result, Path output) throws IOException {
        ReportOutputGuard.rejectSourceOverwrite(result, output);
        Path parent = output.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Document document = new Document(PageSize.A4, 36, 36, 40, 40);
        try (OutputStream stream = Files.newOutputStream(output)) {
            PdfWriter.getInstance(document, stream);
            document.open();
            build(document, result);
            document.close();
        } catch (DocumentException failure) {
            throw new IOException("Could not build the PDF report: " + failure.getMessage(), failure);
        }
        return output;
    }

    private static void build(Document document, AnalysisResult result) throws DocumentException {
        QualityScore quality = new QualityScore();
        int score = quality.calculate(result.warnings(), result.totalSourceLines());
        int critical = quality.countCritical(result.warnings());
        int warning = quality.countWarnings(result.warnings());
        int info = quality.countInfo(result.warnings());
        String grade = quality.getRating(score);
        String project = result.projectRoot() == null
                ? "CleanCheck"
                : (result.projectRoot().getFileName() == null
                        ? result.projectRoot().toString()
                        : result.projectRoot().getFileName().toString());

        document.add(new Paragraph("CleanCheck", TITLE));
        document.add(new Paragraph("Java Static Code Analysis Report", SUBTITLE));
        document.add(spacer(10));

        PdfPTable meta = table(new float[] {2f, 5f});
        metaRow(meta, "Project", project);
        metaRow(meta, "Generated", LocalDateTime.now().format(STAMP));
        metaRow(meta, "Files analysed", String.valueOf(result.javaFiles().size()));
        metaRow(meta, "Source lines", String.valueOf(result.totalSourceLines()));
        document.add(meta);

        document.add(heading("Summary"));
        PdfPTable summary = table(new float[] {2f, 5f});
        metaRow(summary, "Quality score", score + " / 100 (" + grade + ")");
        metaRow(summary, "Total issues", String.valueOf(result.warnings().size()));
        coloredRow(summary, "Critical", String.valueOf(critical), CRITICAL);
        coloredRow(summary, "Warning", String.valueOf(warning), WARNING);
        coloredRow(summary, "Info", String.valueOf(info), INFO);
        document.add(summary);

        Map<String, Integer> ruleCounts = new TreeMap<>();
        for (Warning finding : result.warnings()) {
            ruleCounts.merge(clean(finding.getRuleName()), 1, Integer::sum);
        }
        if (!ruleCounts.isEmpty()) {
            document.add(heading("Most frequent issues"));
            PdfPTable top = table(new float[] {6f, 1.5f});
            headerCell(top, "Rule");
            headerCell(top, "Count");
            top.setHeaderRows(1);
            ruleCounts.entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .limit(10)
                    .forEach(entry -> {
                        bodyCell(top, entry.getKey(), BODY);
                        bodyCell(top, String.valueOf(entry.getValue()), BODY);
                    });
            document.add(top);
        }

        if (!result.warnings().isEmpty()) {
            document.newPage();
            document.add(heading("All issues"));
            PdfPTable issues = table(new float[] {3f, 1f, 1.5f, 3f, 6f});
            headerCell(issues, "File");
            headerCell(issues, "Line");
            headerCell(issues, "Severity");
            headerCell(issues, "Rule");
            headerCell(issues, "Message");
            issues.setHeaderRows(1);
            for (Warning finding : result.warnings()) {
                String severity = finding.getSeverity().name();
                bodyCell(issues, shortName(clean(finding.getFileName())), BODY);
                bodyCell(issues, String.valueOf(finding.getLineNumber()), BODY);
                bodyCell(issues, severity, severityFont(severity));
                bodyCell(issues, clean(finding.getRuleName()), BODY);
                bodyCell(issues, clean(finding.getMessage()), BODY);
            }
            document.add(issues);
        }

        Paragraph footer = new Paragraph("Generated by CleanCheck - Java Static Code Analyzer", FOOTER);
        footer.setSpacingBefore(18);
        footer.setAlignment(Element.ALIGN_CENTER);
        document.add(footer);
    }

    private static Paragraph heading(String text) {
        Paragraph paragraph = new Paragraph(text, HEADING);
        paragraph.setSpacingBefore(18);
        paragraph.setSpacingAfter(8);
        return paragraph;
    }

    private static Paragraph spacer(float height) {
        Paragraph paragraph = new Paragraph(" ");
        paragraph.setLeading(height);
        return paragraph;
    }

    private static PdfPTable table(float[] widths) throws DocumentException {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        return table;
    }

    private static void metaRow(PdfPTable table, String label, String value) {
        bodyCell(table, label, LABEL);
        bodyCell(table, clean(value), BODY);
    }

    private static void coloredRow(PdfPTable table, String label, String value, Color color) {
        bodyCell(table, label, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, color));
        bodyCell(table, value, BODY);
    }

    private static void headerCell(PdfPTable table, String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, LABEL));
        cell.setBackgroundColor(HEADER_BG);
        cell.setPadding(5);
        table.addCell(cell);
    }

    private static void bodyCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setPadding(5);
        cell.setBorderColor(HEADER_BG);
        table.addCell(cell);
    }

    private static Font severityFont(String severity) {
        Color color = switch (severity) {
            case "CRITICAL" -> CRITICAL;
            case "WARNING" -> WARNING;
            default -> INFO;
        };
        return FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, color);
    }

    private static String shortName(String fileName) {
        int slash = Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\'));
        return slash >= 0 ? fileName.substring(slash + 1) : fileName;
    }

    /** The built-in PDF fonts only cover Latin text, so other characters become '?'. */
    private static String clean(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder cleaned = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            cleaned.append(c >= 32 && c < 256 ? c : (c == '\n' || c == '\t' ? ' ' : '?'));
        }
        return cleaned.toString();
    }
}