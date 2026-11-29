package com.cleancheck.report;

import com.cleancheck.analysis.Warning;
import com.cleancheck.application.AnalysisResult;
import com.cleancheck.quality.QualityScore;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Generates a self-contained HTML file that is designed to be printed as PDF
 * directly from any browser (File → Print → Save as PDF).
 *
 * <p>This approach works without any external PDF library: the report uses
 * {@code @media print} CSS rules so headers, page-breaks and margins are
 * handled by the browser's PDF engine.  The result is a clean, A4-ready
 * document that any manager or committee member can open.
 *
 * <h3>Usage</h3>
 * <pre>
 *   Path report = PdfReportExporter.write(result, Path.of("report-printable.html"));
 *   // Open in browser and print → Save as PDF
 * </pre>
 */
public final class PdfReportExporter {

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private PdfReportExporter() {
    }

    public static Path write(AnalysisResult result, Path output) throws IOException {
        Files.createDirectories(output.getParent() == null ? Path.of(".") : output.getParent());
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(output, StandardCharsets.UTF_8))) {
            write(result, w);
        }
        return output;
    }

    private static void write(AnalysisResult result, PrintWriter w) {
        QualityScore qs = new QualityScore();
        int score = qs.calculate(result.warnings(), result.totalSourceLines());
        int critical = qs.countCritical(result.warnings());
        int warning  = qs.countWarnings(result.warnings());
        int info     = qs.countInfo(result.warnings());
        String grade = qs.getRating(score);
        String project = result.projectRoot().getFileName() == null
                ? result.projectRoot().toString()
                : result.projectRoot().getFileName().toString();
        String stamp = LocalDateTime.now().format(STAMP);

        w.println("<!DOCTYPE html>");
        w.println("<html lang=\"en\"><head>");
        w.println("<meta charset=\"utf-8\"/>");
        w.println("<title>CleanCheck Report — " + esc(project) + "</title>");
        w.println("<style>");
        w.println(css());
        w.println("</style></head><body>");

        // Cover page
        w.println("<div class=\"cover\">");
        w.println("  <div class=\"logo\">CleanCheck</div>");
        w.println("  <div class=\"sub\">Java Static Code Analysis Report</div>");
        w.println("  <div class=\"score-ring\" style=\"--score:" + score + "\">");
        w.println("    <span class=\"score-number\">" + score + "</span>");
        w.println("    <span class=\"score-label\">" + grade + "</span>");
        w.println("  </div>");
        w.println("  <table class=\"cover-meta\">");
        w.println("    <tr><th>Project</th><td>" + esc(project) + "</td></tr>");
        w.println("    <tr><th>Generated</th><td>" + esc(stamp) + "</td></tr>");
        w.println("    <tr><th>Files analysed</th><td>" + result.javaFiles().size() + "</td></tr>");
        w.println("    <tr><th>Source lines</th><td>" + result.totalSourceLines() + "</td></tr>");
        w.println("  </table>");
        w.println("</div>");

        // Summary
        w.println("<div class=\"page-break\"></div>");
        w.println("<h1>Summary</h1>");
        w.println("<table class=\"summary\">");
        w.println("  <tr><th>Total issues</th><td>" + result.warnings().size() + "</td></tr>");
        w.println("  <tr><th class=\"critical\">Critical</th><td>" + critical + "</td></tr>");
        w.println("  <tr><th class=\"warning\">Warning</th><td>" + warning + "</td></tr>");
        w.println("  <tr><th class=\"info\">Info</th><td>" + info + "</td></tr>");
        w.println("  <tr><th>Quality score</th><td>" + score + " / 100 (" + grade + ")</td></tr>");
        w.println("</table>");

        // Top rules
        Map<String, Integer> ruleCounts = new TreeMap<>();
        for (Warning warn : result.warnings()) {
            ruleCounts.merge(warn.getRuleName(), 1, Integer::sum);
        }
        if (!ruleCounts.isEmpty()) {
            w.println("<h2>Most frequent issues</h2><table class=\"issues-tbl\">");
            w.println("<tr><th>Rule</th><th>Count</th></tr>");
            ruleCounts.entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .limit(10)
                    .forEach(e -> w.println(
                            "<tr><td>" + esc(e.getKey()) + "</td><td>" + e.getValue() + "</td></tr>"));
            w.println("</table>");
        }

        // Issues detail
        if (!result.warnings().isEmpty()) {
            w.println("<div class=\"page-break\"></div>");
            w.println("<h1>All Issues</h1>");
            w.println("<table class=\"issues-tbl\">");
            w.println("<tr><th>File</th><th>Line</th><th>Severity</th><th>Rule</th><th>Message</th></tr>");
            for (Warning warn : result.warnings()) {
                String sev = warn.getSeverity().name();
                w.println("<tr class=\"sev-" + sev.toLowerCase(Locale.ROOT) + "\">");
                w.println("  <td>" + esc(shortName(warn.getFileName())) + "</td>");
                w.println("  <td>" + warn.getLineNumber() + "</td>");
                w.println("  <td><span class=\"badge " + sev.toLowerCase(Locale.ROOT) + "\">" + sev + "</span></td>");
                w.println("  <td>" + esc(warn.getRuleName()) + "</td>");
                w.println("  <td>" + esc(warn.getMessage()) + "</td>");
                w.println("</tr>");
            }
            w.println("</table>");
        }

        w.println("<div class=\"footer\">Generated by CleanCheck — Java Static Code Analyzer</div>");
        w.println("</body></html>");
    }

    private static String shortName(String fileName) {
        int slash = Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\'));
        return slash >= 0 ? fileName.substring(slash + 1) : fileName;
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;")
                .replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String css() {
        return """
                * { box-sizing: border-box; margin: 0; padding: 0; }
                body { font-family: 'Segoe UI', Arial, sans-serif; color: #1a1a2e; font-size: 11pt; }
                h1 { font-size: 18pt; margin: 24px 0 12px; border-bottom: 2px solid #2563eb; padding-bottom: 6px; }
                h2 { font-size: 14pt; margin: 18px 0 8px; }
                .cover { text-align: center; padding: 60px 40px; min-height: 100vh;
                         display: flex; flex-direction: column; align-items: center; justify-content: center;
                         background: linear-gradient(135deg,#0f172a 0%,#1e3a5f 100%); color: #fff; }
                .logo { font-size: 36pt; font-weight: 900; letter-spacing: -1px; color: #60a5fa; }
                .sub  { font-size: 13pt; color: #94a3b8; margin: 8px 0 32px; }
                .score-ring { width: 140px; height: 140px; border-radius: 50%;
                              background: conic-gradient(#22c55e calc(var(--score) * 1%), #334155 0);
                              display: flex; flex-direction: column;
                              align-items: center; justify-content: center;
                              margin-bottom: 32px; }
                .score-number { font-size: 36pt; font-weight: 900; }
                .score-label  { font-size: 11pt; color: #94a3b8; }
                .cover-meta { border-collapse: collapse; width: 420px; margin-top: 24px; color: #e2e8f0; }
                .cover-meta th,td { padding: 8px 14px; border: 1px solid rgba(255,255,255,.18); text-align: left; }
                .cover-meta th { background: rgba(255,255,255,.08); font-weight: 600; }
                .summary { border-collapse: collapse; width: 100%; max-width: 480px; margin-bottom: 24px; }
                .summary th, .summary td { padding: 8px 14px; border: 1px solid #e2e8f0; }
                .summary th { background: #f1f5f9; font-weight: 600; }
                .summary th.critical { color: #dc2626; }
                .summary th.warning  { color: #d97706; }
                .summary th.info     { color: #2563eb; }
                .issues-tbl { border-collapse: collapse; width: 100%; font-size: 9.5pt; margin-bottom: 24px; }
                .issues-tbl th,td { border: 1px solid #e2e8f0; padding: 6px 10px; vertical-align: top; }
                .issues-tbl th { background: #f1f5f9; font-weight: 600; }
                .sev-critical { background: #fff5f5; }
                .sev-warning  { background: #fffbeb; }
                .badge { display: inline-block; padding: 2px 7px; border-radius: 999px;
                         font-size: 8.5pt; font-weight: 700; }
                .badge.critical { background: #fee2e2; color: #b91c1c; }
                .badge.warning  { background: #fef3c7; color: #b45309; }
                .badge.info     { background: #dbeafe; color: #1d4ed8; }
                .page-break { page-break-before: always; }
                .footer { text-align: center; color: #94a3b8; font-size: 9pt; margin-top: 32px; }
                @media print {
                  .cover { -webkit-print-color-adjust: exact; print-color-adjust: exact; }
                  .page-break { page-break-before: always; }
                }
                """;
    }
}
