package com.cleancheck.application;

import com.cleancheck.config.RuleConfig;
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
import java.util.Map;
import java.util.function.BiConsumer;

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
                    + "[--csv file] [--pdf file] [--min-score N] [--fail-on-critical] "
                    + "[--notify-slack URL] [--notify-email address]");
            return EXIT_ERROR;
        }
        Path project = Path.of(args[0]).toAbsolutePath().normalize();
        CliOptions options = new CliOptions();

        try {
            parseOptions(args, options);
        } catch (RuntimeException ex) {
            err.println("Invalid arguments: " + ex.getMessage());
            return EXIT_ERROR;
        }
        RuleConfig.GateConfig gateDefaults = RuleConfig.loadGateConfig(project);
        if (!options.minScoreProvided && gateDefaults.minScore() != null) {
            options.minScore = gateDefaults.minScore();
        }
        if (!options.failOnCriticalProvided && gateDefaults.failOnCritical() != null) {
            options.failOnCritical = gateDefaults.failOnCritical();
        }
        if (options.minScore < 0 || options.minScore > 100) {
            err.println("Invalid --min-score: value must be between 0 and 100.");
            return EXIT_ERROR;
        }
        try {
            rejectCollidingOutputs(options.jsonFile, options.htmlFile, options.sarifFile,
                    options.csvFile, options.pdfReportFile);
        } catch (IOException ex) {
            err.println("Invalid report destinations: " + ex.getMessage());
            return EXIT_ERROR;
        }
        try {
            AnalysisResult result = new ProjectAnalyzer().analyze(project);
            QualityScore quality = new QualityScore();
            int score = quality.calculate(result.warnings(), result.totalSourceLines());
            int critical = quality.countCritical(result.warnings());
            if (options.jsonFile      != null) JsonReportExporter.write(result, options.jsonFile);
            if (options.sarifFile     != null) SarifReportExporter.write(result, options.sarifFile);
            if (options.csvFile       != null) CsvReportExporter.write(result, options.csvFile);
            if (options.htmlFile      != null) new HtmlReportGenerator().generateStandalone(result, options.htmlFile);
            if (options.pdfReportFile != null) com.cleancheck.report.PdfReportExporter.write(result, options.pdfReportFile);

            QualityGate gate = new QualityGate(options.minScore, score, options.failOnCritical ? critical : 0);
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
                if (options.slackWebhook != null && !options.slackWebhook.isBlank()) {
                    String projectName = project.getFileName() == null
                            ? project.toString() : project.getFileName().toString();
                    sendSlackNotification(options.slackWebhook, score, critical,
                            result.warnings().size(), projectName, err);
                }
                if (options.notifyEmail != null && !options.notifyEmail.isBlank()) {
                    // Log only: full SMTP would need a mail library;
                    // this records the intent so a CI wrapper can act on it.
                    out.println("NOTIFY_EMAIL=" + options.notifyEmail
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

    private static final class CliOptions {
        private Path jsonFile;
        private Path htmlFile;
        private Path sarifFile;
        private Path csvFile;
        private Path pdfReportFile;
        private int minScore;
        private boolean minScoreProvided;
        private boolean failOnCritical;
        private boolean failOnCriticalProvided;
        private String slackWebhook;
        private String notifyEmail;
    }

    private static final Map<String, BiConsumer<CliOptions, String>> VALUE_OPTIONS = Map.of(
            "--json", (opts, value) -> opts.jsonFile = Path.of(value),
            "--html", (opts, value) -> opts.htmlFile = Path.of(value),
            "--sarif", (opts, value) -> opts.sarifFile = Path.of(value),
            "--csv", (opts, value) -> opts.csvFile = Path.of(value),
            "--pdf", (opts, value) -> opts.pdfReportFile = Path.of(value),
            "--min-score", (opts, value) -> {
                opts.minScore = Integer.parseInt(value);
                opts.minScoreProvided = true;
            },
            "--notify-slack", (opts, value) -> opts.slackWebhook = value,
            "--notify-email", (opts, value) -> opts.notifyEmail = value
    );

    private static void parseOptions(String[] args, CliOptions options) {
        for (int i = 1; i < args.length; i++) {
            String flag = args[i];
            if ("--fail-on-critical".equals(flag)) {
                options.failOnCritical = true;
                options.failOnCriticalProvided = true;
                continue;
            }
            BiConsumer<CliOptions, String> handler = VALUE_OPTIONS.get(flag);
            if (handler == null) {
                throw new IllegalArgumentException("Unknown option: " + flag);
            }
            handler.accept(options, requireValue(args, ++i, flag));
        }
    }

    // --- Slack notification via incoming webhook (HTTP POST, no extra libs) ---
    private static void sendSlackNotification(String webhookUrl, int score, int critical,
            int total, String project, PrintStream err) {
        try {
            String markdownText = "*CleanCheck Quality Gate FAILED* :x:\n"
                    + "Project: `" + project + "`\n"
                    + "Score: `" + score + "/100` | "
                    + "Critical: `" + critical + "` | "
                    + "Total issues: `" + total + "`";
            String payload = "{\"text\":" + JsonReportExporter.quote(markdownText) + "}";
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
        } catch (IOException | IllegalArgumentException ex) {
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
