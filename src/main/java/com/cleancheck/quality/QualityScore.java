package com.cleancheck.quality;

import com.cleancheck.application.ConsoleOutput;

import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Quality score from 100 down to 0.
 * <p>
 * Penalties are weighted by rule severity <em>and</em> by rule importance,
 * then normalised per 100 lines of source so a small sample and a large
 * codebase can be compared more fairly (same issue density → similar score).
 * <p>
 * Security rules carry a heavier multiplier than style rules because they
 * represent real attack surface, not just readability concerns.
 */
public class QualityScore {

    private static final int STARTING_SCORE = 100;
    private static final int CRITICAL_PENALTY = 5;
    private static final int WARNING_PENALTY = 2;
    private static final int INFO_PENALTY = 1;

    /**
     * Per-rule weight multipliers (applied on top of the severity penalty).
     * Rules not listed here default to 1.0.
     */
    private static final Map<String, Double> RULE_WEIGHTS = Map.ofEntries(
            // --- OWASP / security rules (highest risk) ---
            Map.entry("sql injection",        4.0),
            Map.entry("hardcoded secret",     3.5),
            Map.entry("command injection",    3.5),
            Map.entry("unsafe deserialization",3.0),
            Map.entry("path traversal",       2.5),
            Map.entry("weak cryptography",    2.0),
            Map.entry("insecure random",      2.0),
            Map.entry("information leak",     1.8),
            Map.entry("disabled certificate check", 2.0),
            Map.entry("xml external entity",  2.5),
            // --- logic / correctness rules ---
            Map.entry("empty catch",          2.0),
            Map.entry("infinite loop",        2.0),
            Map.entry("string comparison",    1.8),
            Map.entry("equals hashcode",      1.8),
            Map.entry("unclosed resource",    1.5),
            // --- design rules ---
            Map.entry("cyclomatic complexity",1.4),
            Map.entry("deep nesting",         1.2),
            Map.entry("solid srp",            1.2),
            Map.entry("solid ocp",            1.1),
            Map.entry("solid lsp",            1.2),
            Map.entry("solid isp",            1.1),
            Map.entry("solid dip",            1.1),
            Map.entry("duplicate code",       1.3),
            Map.entry("long method",          1.1),
            Map.entry("class length",         1.0),
            // --- style / low-risk rules ---
            Map.entry("magic number",         0.6),
            Map.entry("system out",           0.5),
            Map.entry("unused import",        0.4),
            Map.entry("unused variable",      0.7),
            Map.entry("naming convention",    0.7),
            Map.entry("missing package",      0.8)
    );

    /**
     * Density-aware, weighted score.
     * {@code totalSourceLines} should be the sum of lines in analysed
     * {@code .java} files (comments and blanks still count as size).
     */
    public int calculate(List<Warning> warnings, int totalSourceLines) {
        double rawPenalty = 0.0;
        for (Warning warning : warnings) {
            int base = switch (warning.getSeverity()) {
                case CRITICAL -> CRITICAL_PENALTY;
                case WARNING  -> WARNING_PENALTY;
                case INFO     -> INFO_PENALTY;
            };
            double weight = RULE_WEIGHTS.getOrDefault(
                    warning.getRuleName().toLowerCase(java.util.Locale.ROOT), 1.0);
            rawPenalty += base * weight;
        }
        double hundredsOfLines = Math.max(1.0, totalSourceLines / 100.0);
        int score = (int) Math.round(STARTING_SCORE - (rawPenalty / hundredsOfLines));
        return Math.max(0, Math.min(100, score));
    }

    /**
     * Fallback when line count is unknown: treat the project as 100 lines
     * (one unit), which matches the historic absolute penalty scale.
     */
    public int calculate(List<Warning> warnings) {
        return calculate(warnings, 100);
    }

    public int countCritical(List<Warning> warnings) {
        return countBySeverity(warnings, Severity.CRITICAL);
    }

    public int countWarnings(List<Warning> warnings) {
        return countBySeverity(warnings, Severity.WARNING);
    }

    public int countInfo(List<Warning> warnings) {
        return countBySeverity(warnings, Severity.INFO);
    }

    private int countBySeverity(List<Warning> warnings, Severity severity) {
        int count = 0;
        for (Warning warning : warnings) {
            if (warning.getSeverity() == severity) {
                count++;
            }
        }
        return count;
    }

    public String getRating(int score) {
        if (score >= 90) {
            return "Excellent";
        }
        if (score >= 75) {
            return "Good";
        }
        if (score >= 50) {
            return "Fair";
        }
        return "Poor";
    }

    public void printMostCommonProblems(List<Warning> warnings) {
        Map<String, Integer> counts = new TreeMap<>();
        for (Warning warning : warnings) {
            counts.merge(warning.getRuleName(), 1, Integer::sum);
        }

        ConsoleOutput.out().println("Most common problems:");
        if (counts.isEmpty()) {
            ConsoleOutput.out().println("  none");
            return;
        }

        counts.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .forEach(e -> ConsoleOutput.out().println("  " + e.getKey() + " : " + e.getValue()));
    }
}
