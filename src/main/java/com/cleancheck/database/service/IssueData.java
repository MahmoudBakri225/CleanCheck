package com.cleancheck.database.service;

/**
 * Lightweight read-only snapshot of one stored issue,
 * used by comparison services and the baseline export.
 */
public record IssueData(
        String fileName,
        int    lineNumber,
        String ruleName,
        String severity,
        String message,
        String suggestion,
        String fingerprint) {
}
