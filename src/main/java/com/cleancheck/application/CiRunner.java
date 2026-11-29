package com.cleancheck.application;

import com.cleancheck.analysis.Severity;
import com.cleancheck.quality.QualityGate;
import com.cleancheck.quality.QualityScore;
import com.cleancheck.report.HtmlReportGenerator;
import com.cleancheck.report.CsvReportExporter;
import com.cleancheck.report.JsonReportExporter;
import com.cleancheck.report.SarifReportExporter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Read-only command line entry point for CI pipelines.
 * Usage: CiRunner &lt;project&gt; [--json file] [--html file] [--sarif file] [--csv file]
 *                            [--min-score N] [--fail-on-critical]
 *                            [--notify-slack URL] [--notify-email address]
 * Exit codes: 0 gate passed, 1 gate failed, 2 usage or I/O error.
 * Separate from CleanCheck on purpose: the GUI calls CleanCheck.main in-process,
 * so it must never exit the JVM.
 */
public final class CiRunner {
    public static final int EXIT_PASSED = 0;
    public static final int EXIT_GATE_FAILED = 1;
    public static final int EXIT_ERROR = 2;

    private CiRunner() {
    }

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 0) {
            err.println("Usage: CiRunner <project> [--json file] [--html file] [--sarif file] "
                    + "[--csv file] [--min-score N] [--fail-on-critical] "
                    + "[--notify-slack URL] [--notify-email address]");
            return EXIT_ERROR;
        }
        Path project = Path.of(args[0]);
        Path jsonFile = null;
        Path htmlFile = null;
        Path sarifFile = null;
        Path csvFile = null;
        Path pdfReportFile = null;
        int minScore = 0;
        boolean failOnCritical = false;
        String slackWebhook = null;
        String notifyEmail = null;

        try {
            for (int i = 1; i < args.length; i++) {
                switch (args[i]) {
                    case "--json"           -> jsonFile      = Path.of(requireValue(args, ++i, "--json"));
                    case "--html"           -> htmlFile      = Path.of(requireValue(args, ++i, "--html"));
                    case "--sarif"          -> sarifFile     = Path.of(requireValue(args, ++i, "--sarif"));
                    case "--csv"            -> csvFile       = Path.of(requireValue(args, ++i, "--csv"));
                    case "--pdf"            -> pdfReportFile = Path.of(requireValue(args, ++i, "--pdf"));
                    case "--min-score"      -> minScore      = Integer.parseInt(requireValue(args, ++i, "--min-score"));
                    case "--fail-on-critical" -> failOnCritical = true;
                    case "--notify-slack"   -> slackWebhook  = requireValue(args, ++i, "--notify-slack");
                    case "--notify-email"   -> notifyEmail   = requireValue(args, ++i, "--notify-email");
                    default -> {
                        err.println("Unknown option: " + args[i]);
                        return EXIT_ERROR;
                    }
                }
            }
        } catch (RuntimeException ex) {
            err.println("Invalid arguments: " + ex.getMessage());
            return EXIT_ERROR;
        }
        if (minScore < 0 || minScore > 100) {
            err.println("Invalid --min-score: value must be between 0 and 100.");
            return EXIT_ERROR;
        }
        try {
            rejectCollidingOutputs(jsonFile, htmlFile, sarifFile, csvFile);
        } catch (IOException ex) {
            err.println("Invalid report destinations: " + ex.getMessage());
            return EXIT_ERROR;
        }
        try {
            AnalysisResult result = new ProjectAnalyzer().analyze(project);
            QualityScore quality = new QualityScore();
            int score = quality.calculate(result.warnings(), result.totalSourceLines());
            int critical = quality.countCritical(result.warnings());
            if (jsonFile  != null) JsonReportExporter.write(result, jsonFile);
            if (sarifFile != null) SarifReportExporter.write(result, sarifFile);
            if (csvFile   != null) CsvReportExporter.write(result, csvFile);
            if (htmlFile  != null) new HtmlReportGenerator().generateStandalone(result, htmlFile);
            if (pdfReportFile != null) com.cleancheck.report.PdfReportExporter.write(result, pdfReportFile);

            QualityGate gate = new QualityGate(minScore, score, failOnCritical ? critical : 0);
            String summary = "CleanCheck CI: files=" + result.javaFiles().size()
                    + " issues=" + result.warnings().size()
                    + " critical=" + critical
                    + " score=" + score
                    + " gate=" + gate.getStatus();
            out.println(summary);
            out.println(gate.getReason());

            boolean passed = gate.isPassed();

            // --- optional notifications on gate failure ---
            if (!passed) {
                if (slackWebhook != null && !slackWebhook.isBlank()) {
                    sendSlackNotification(slackWebhook, score, critical,
                            result.warnings().size(), project.getFileName().toString(), err);
                }
                if (notifyEmail != null && !notifyEmail.isBlank()) {
                    // Log only: full SMTP would need a mail library;
                    // this records the intent so a CI wrapper can act on it.
                    out.println("NOTIFY_EMAIL=" + notifyEmail
                            + " SUBJECT=[CleanCheck] Gate failed: score=" + score);
                }
            }

            return passed ? EXIT_PASSED : EXIT_GATE_FAILED;
        } catch (IOException | RuntimeException ex) {
            // A crash must not look like a failed quality gate (exit 1), so it is reported as exit 2.
            err.println("ERROR: " + ex.getMessage());
            return EXIT_ERROR;
        }
    }

    // --- Slack notification via incoming webhook (HTTP POST, no extra libs) ---
    private static void sendSlackNotification(String webhookUrl, int score, int critical,
            int total, String project, PrintStream err) {
        try {
            String payload = "{"
                    + "\"text\":\"*CleanCheck Quality Gate FAILED* :x:\\n"
                    + "Project: `" + project + "`\\n"
                    + "Score: `" + score + "/100` | "
                    + "Critical: `" + critical + "` | "
                    + "Total issues: `" + total + "`\""
                    + "}";
            byte[] body = payload.getBytes(StandardCharsets.UTF_8);
            HttpURLConnection conn = (HttpURLConnection) URI.create(webhookUrl).toURL().openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setConnectTimeout(5_000);
            conn.setReadTimeout(5_000);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body);
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                err.println("Slack notification returned HTTP " + code);
            }
        } catch (Exception ex) {
            // Notification failure must never abort the CI run.
            err.println("Could not send Slack notification: " + ex.getMessage());
        }
    }

    private static String requireValue(String[] args, int index, String option) {
        if (index >= args.length || args[index].startsWith("--")) {
            throw new IllegalArgumentException("Missing file/value after " + option + ".");
        }
        return args[index];
    }

    private static void rejectCollidingOutputs(Path... targets) throws IOException {
        List<Path> selected = new ArrayList<>();
        for (Path target : targets) {
            if (target == null) {
                continue;
            }
            if (target.getFileName() == null) {
                throw new IOException("Report output must be a file: " + target);
            }
            Path normalized = target.toAbsolutePath().normalize();
            for (Path previous : selected) {
                if (sameDestination(normalized, previous)) {
                    throw new IOException("Two report formats target the same file: " + target);
                }
            }
            selected.add(normalized);
        }
    }

    private static boolean sameDestination(Path first, Path second) throws IOException {
        if (first.equals(second)) {
            return true;
        }
        if (Files.exists(first) && Files.exists(second) && Files.isSameFile(first, second)) {
            return true;
        }
        Path firstParent = first.getParent();
        Path secondParent = second.getParent();
        return firstParent != null && secondParent != null
                && first.getFileName().equals(second.getFileName())
                && Files.exists(firstParent) && Files.exists(secondParent)
                && Files.isSameFile(firstParent, secondParent);
    }
}
