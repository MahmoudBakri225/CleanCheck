package com.cleancheck.fix;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Safe automatic fixes orchestrator. Line-level edits live in {@link SourceLineFixes}.
 */
public class FixEngine {

    private final SourceLineFixes lines = new SourceLineFixes();

    public static boolean supportsAutomaticFix(String ruleName, String message) {
        if (ruleName == null) {
            return false;
        }
        String rule = ruleName.trim();
        if (rule.equalsIgnoreCase("Data Type")) {
            return message == null
                    || message.contains("does not exist")
                    || message.contains("not a valid Java type")
                    || message.contains("string")
                    || message.contains("Int")
                    || message.contains("Char")
                    || message.toLowerCase(Locale.ROOT).contains("floating");
        }
        return rule.equalsIgnoreCase("Encapsulation")
                || rule.equalsIgnoreCase("System Out")
                || rule.equalsIgnoreCase("Naming Convention")
                || rule.equalsIgnoreCase("Missing Package")
                || rule.equalsIgnoreCase("Magic Number")
                || rule.equalsIgnoreCase("Unused Import")
                || rule.equalsIgnoreCase("String Comparison")
                || rule.equalsIgnoreCase("Unused Variable")
                || (rule.equalsIgnoreCase("Information Leak")
                        && (message == null || message.contains("printStackTrace")));
    }

    public List<FixResult> applyFix(Path javaFile, String ruleName, int lineNumber)
            throws IOException {
        SourceFileIO.Source source = SourceFileIO.read(javaFile);
        String before = source.text();
        String after = transform(javaFile, before, ruleName, lineNumber);

        if (ruleName == null) {
            return List.of(new FixResult(javaFile.getFileName().toString(), null, false));
        }
        if (!before.equals(after)) {
            SourceFileIO.write(javaFile, after, source.charset());
        }
        return List.of(new FixResult(
                javaFile.getFileName().toString(),
                ruleName,
                !before.equals(after)
        ));
    }

    /**
     * Dry run: would {@link #applyFix} change this exact finding? Nothing is written.
     * The Issues page uses it so only findings that really can be fixed show "Auto-fix".
     */
    public boolean canFix(Path javaFile, String ruleName, int lineNumber) {
        if (ruleName == null || javaFile == null) {
            return false;
        }
        try {
            String before = SourceFileIO.read(javaFile).text();
            return !before.equals(transform(javaFile, before, ruleName, lineNumber));
        } catch (IOException | RuntimeException ex) {
            return false;
        }
    }

    private String transform(Path javaFile, String before, String ruleName, int lineNumber) {
        String after = before;
        if (ruleName == null) {
            return after;
        }
        if (ruleName.equalsIgnoreCase("Data Type")) {
            after = lines.fixTypeLine(before, lineNumber);
        } else if (ruleName.equalsIgnoreCase("Encapsulation")) {
            after = lines.fixEncapsulationLine(before, lineNumber, javaFile);
        } else if (ruleName.equalsIgnoreCase("System Out")) {
            after = lines.fixSystemOutLine(before, lineNumber, javaFile);
        } else if (ruleName.equalsIgnoreCase("Naming Convention")) {
            after = lines.fixNamingLine(before, lineNumber, javaFile);
        } else if (ruleName.equalsIgnoreCase("Missing Package")) {
            after = lines.fixMissingPackage(before, javaFile);
        } else if (ruleName.equalsIgnoreCase("Magic Number")) {
            after = lines.fixMagicNumber(before, lineNumber);
        } else if (ruleName.equalsIgnoreCase("Unused Import")) {
            after = lines.fixUnusedImport(before, lineNumber);
        } else if (ruleName.equalsIgnoreCase("String Comparison")) {
            after = lines.fixStringComparison(before, lineNumber);
        } else if (ruleName.equalsIgnoreCase("Unused Variable")) {
            after = lines.fixUnusedVariable(before, lineNumber);
        } else if (ruleName.equalsIgnoreCase("Information Leak")) {
            after = lines.fixPrintStackTrace(before, lineNumber, javaFile);
        }
        return after;
    }

    public List<FixResult> applyFix(Path javaFile, String ruleName) throws IOException {
        return applyFix(javaFile, ruleName, -1);
    }

    public List<FixResult> applyFixes(Path javaFile) throws IOException {
        SourceFileIO.Source source = SourceFileIO.read(javaFile);
        String before = source.text();
        String after = lines.fixAllTypeErrors(before);
        if (before.equals(after)) {
            return List.of();
        }
        SourceFileIO.write(javaFile, after, source.charset());
        return List.of(new FixResult(javaFile.getFileName().toString(), "Data Type", true));
    }

    public List<FixResult> applyFixes(List<Path> javaFiles) throws IOException {
        List<FixResult> results = new ArrayList<>();
        for (Path javaFile : javaFiles) {
            results.addAll(applyFixes(javaFile));
        }
        return results;
    }
}
