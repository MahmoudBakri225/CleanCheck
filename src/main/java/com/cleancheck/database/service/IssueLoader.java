package com.cleancheck.database.service;

import com.cleancheck.database.DatabaseConnection;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

/** Loads the stored issues of one scan from SQLite. */
final class IssueLoader {

    private IssueLoader() {
    }

    /*
     * =========================================================
     * LOAD ISSUES
     * =========================================================
     */

    static List<IssueData> loadIssues(
            int scanId
    ) {

        List<IssueData> issues =
                new ArrayList<>();

        String sql =
                "SELECT FileName, "
                        + "LineNumber, "
                        + "RuleName, "
                        + "Severity, "
                        + "Message, "
                        + "Suggestion "
                        + "FROM Issue "
                        + "WHERE ScanId = ? "
                        + "ORDER BY FileName, "
                        + "RuleName, "
                        + "LineNumber";

        try (
                Connection connection =
                        new DatabaseConnection()
                                .getConnection();

                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {

            statement.setInt(
                    1,
                    scanId
            );

            try (
                    ResultSet resultSet =
                            statement.executeQuery()
            ) {

                while (resultSet.next()) {

                    String fileName   = resultSet.getString("FileName");
                    int    lineNumber = resultSet.getInt("LineNumber");
                    String ruleName   = resultSet.getString("RuleName");
                    String severity   = resultSet.getString("Severity");
                    String message    = resultSet.getString("Message");
                    String suggestion = resultSet.getString("Suggestion");
                    String fingerprint = IssueMatcher.createFingerprint(fileName, ruleName, message);

                    issues.add(new IssueData(
                            fileName, lineNumber, ruleName,
                            severity, message, suggestion, fingerprint));
                }
            }

        } catch (Exception e) {
            throw new IllegalStateException("Unable to load issue history for scan " + scanId, e);
        }

        return issues;
    }

    /*
     * =========================================================
     * COMPARISON RESULT
     * =========================================================
     */
}
