package com.cleancheck.application;

import com.cleancheck.analysis.Warning;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * IDE-friendly problem list (one finding per line) for External Tools / NetBeans / IntelliJ regex parsers:
 * {@code path:line: SEVERITY: rule: message}
 */
public final class IdeBridge {

    private IdeBridge() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage: IdeBridge <project-or-file>");
            System.exit(2);
        }
        Path target = Path.of(args[0]).toAbsolutePath().normalize();
        if (!java.nio.file.Files.exists(target)) {
            System.err.println("Path does not exist: " + target);
            System.exit(2);
        }
        boolean singleFile = java.nio.file.Files.isRegularFile(target);
        Path root = singleFile ? target.getParent() : target;
        AnalysisResult result = new ProjectAnalyzer().analyze(root);
        List<Warning> warnings = result.warnings();
        if (singleFile) {
            String targetRelative = SourceDiscovery.relativeName(root, target);
            warnings = warnings.stream()
                    .filter(w -> targetRelative.equals(w.getFileName()))
                    .toList();
        }
        printProblems(warnings);
        System.exit(warnings.isEmpty() ? 0 : 1);
    }

    public static void printProblems(List<Warning> warnings) {
        for (Warning w : warnings) {
            System.out.println(
                    w.getFileName() + ":" + w.getLineNumber() + ": "
                            + w.getSeverity() + ": "
                            + w.getRuleName() + ": "
                            + w.getMessage());
        }
    }
}
