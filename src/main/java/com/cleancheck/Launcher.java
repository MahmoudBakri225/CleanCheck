package com.cleancheck;

import com.cleancheck.application.CiRunner;
import com.cleancheck.application.CleanCheck;
import com.cleancheck.application.IdeBridge;
import com.cleancheck.application.WebServer;
import com.cleancheck.classmode.ClassHtmlReportExporter;
import com.cleancheck.classmode.ClassMode;
import com.cleancheck.classmode.ClassReport;
import com.cleancheck.config.RuleConfig;
import com.cleancheck.database.DatabaseHistoryReset;
import com.cleancheck.ui.CleanCheckGUI;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Main class of the runnable jar. It is deliberately not a JavaFX Application, which is what lets
 * a plain {@code java -jar cleancheck.jar} start JavaFX from the classpath.
 */
public final class Launcher {

    private static final String DEFAULT_VERSION = "1.0.0";

    @FunctionalInterface
    private interface ModeRunner {
        void run(String[] rest) throws IOException;
    }

    private static final Map<String, ModeRunner> MODES = Map.of(
            "gui", CleanCheckGUI::main,
            "ci", CiRunner::main,
            "scan", Launcher::runScan,
            "web", rest -> WebServer.main(rest.length == 0 ? new String[]{"."} : rest),
            "ide", IdeBridge::main,
            "classmode", Launcher::runClassMode,
            "init", Launcher::runInit,
            "reset-history", DatabaseHistoryReset::main
    );

    private Launcher() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            CleanCheckGUI.main(args);
            return;
        }
        String first = args[0];
        if (handleHelpOrVersion(first, System.out)) {
            return;
        }
        String mode = first.toLowerCase(java.util.Locale.ROOT);
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        ModeRunner runner = MODES.get(mode);
        if (runner != null) {
            runner.run(rest);
            return;
        }
        if (looksLikeProjectArgs(args)) {
            CleanCheck.main(withAnalyzeOnly(args));
            return;
        }
        System.err.println("Unknown mode '" + first + "'.");
        printUsage(System.err);
        System.exit(2);
    }

    private static void runScan(String[] rest) {
        if (rest.length == 0) {
            System.err.println("Usage: CleanCheck scan <project>");
            System.exit(2);
            return;
        }
        CleanCheck.main(withAnalyzeOnly(rest));
    }

    static boolean handleHelpOrVersion(String first, PrintStream out) {
        String normalized = first.toLowerCase(java.util.Locale.ROOT);
        if ("--help".equals(normalized) || "-h".equals(normalized) || "help".equals(normalized)) {
            printUsage(out);
            return true;
        }
        if ("--version".equals(normalized) || "-v".equals(normalized) || "version".equals(normalized)) {
            out.println("CleanCheck " + version());
            return true;
        }
        return false;
    }

    static String version() {
        Package pkg = Launcher.class.getPackage();
        String v = pkg == null ? null : pkg.getImplementationVersion();
        return (v == null || v.isBlank()) ? DEFAULT_VERSION : v;
    }

    static void printUsage(PrintStream out) {
        out.println("""
                CleanCheck — Offline Java Static Code Analyzer
                Usage:
                  java -jar cleancheck.jar                          Launch desktop GUI
                  java -jar cleancheck.jar gui                      Launch desktop GUI
                  java -jar cleancheck.jar scan <project>           Analyze project (read-only)
                  java -jar cleancheck.jar <project>                Same as 'scan <project>'
                  java -jar cleancheck.jar ci <project> [options]   CI quality-gate runner
                  java -jar cleancheck.jar web [project] [port]     Start Web UI & REST API (default . 8080)
                  java -jar cleancheck.jar ide <project-or-file>    IDE one-line problem output
                  java -jar cleancheck.jar classmode <dir> [out]    Batch analyze student projects
                  java -jar cleancheck.jar init [project] [--force] Generate cleancheck.properties
                  java -jar cleancheck.jar reset-history <id> --confirm  Delete stored project history
                  java -jar cleancheck.jar --help | --version       Show help or version""");
    }

    static void runInit(String[] rest) {
        Path project = Path.of(".");
        boolean force = false;
        for (String arg : rest) {
            if ("--force".equalsIgnoreCase(arg)) {
                force = true;
            } else {
                project = Path.of(arg);
            }
        }
        try {
            Path created = RuleConfig.writeDefaultConfig(project, force);
            System.out.println("Created CleanCheck config: " + created);
        } catch (IOException ex) {
            System.err.println("Could not create config: " + ex.getMessage());
            System.exit(2);
        }
    }

    static boolean looksLikeProjectArgs(String[] args) {
        if (args == null || args.length == 0) {
            return false;
        }
        String first = args[0];
        if (args.length > 1 && "--analyze-only".equalsIgnoreCase(args[1])) {
            return true;
        }
        if (".".equals(first) || "..".equals(first) || first.contains("/") || first.contains("\\")) {
            return true;
        }
        try {
            return Files.exists(Path.of(first));
        } catch (RuntimeException invalidPath) {
            return false;
        }
    }

    static String[] withAnalyzeOnly(String[] args) {
        for (String arg : args) {
            if ("--analyze-only".equalsIgnoreCase(arg)) {
                return args;
            }
        }
        String[] combined = Arrays.copyOf(args, args.length + 1);
        combined[args.length] = "--analyze-only";
        return combined;
    }

    private static void runClassMode(String[] rest) throws IOException {
        if (rest.length == 0) {
            System.err.println("Usage: CleanCheck classmode <class-folder> [output-html]");
            System.exit(2);
            return;
        }
        Path folder = Path.of(rest[0]).toAbsolutePath().normalize();
        List<ClassReport> reports = ClassMode.analyze(folder);
        Path out = rest.length > 1
                ? Path.of(rest[1]).toAbsolutePath().normalize()
                : folder.resolve("reports/CleanCheck_Class_Report.html");
        ClassHtmlReportExporter.export(out, reports, ClassMode.commonRules(reports));
        System.out.println("Class Mode analyzed " + reports.size() + " project(s) -> " + out);
    }
}
