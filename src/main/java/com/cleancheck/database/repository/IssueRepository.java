package com.cleancheck.database.repository;

import com.cleancheck.database.DatabaseConnection;
import com.cleancheck.database.service.IssueData;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import com.cleancheck.analysis.Warning;

public class IssueRepository {

    public void saveIssue(
            int scanId,
            String fileName,
            int lineNumber,
            String ruleName,
            String severity,
            String message,
            String suggestion) {

        try (Connection connection = DatabaseConnection.getConnection()) {
            saveIssue(connection, scanId, fileName, lineNumber, ruleName, severity, message, suggestion);
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to save issue for scan " + scanId, e);
        }
    }

    public void saveIssue(Connection connection, int scanId, String fileName, int lineNumber,
            String ruleName, String severity, String message, String suggestion) throws SQLException {
        String sql = """
                INSERT INTO Issue
                (
                    ScanId, FileName, LineNumber, RuleName,
                    Severity, Message, Suggestion
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, scanId);
            statement.setString(2, fileName);
            statement.setInt(3, lineNumber);
            statement.setString(4, ruleName);
            statement.setString(5, severity);
            statement.setString(6, message);
            statement.setString(7, suggestion);

            statement.executeUpdate();
        }
    }

    public void saveIssues(Connection connection, int scanId, List<Warning> findings) throws SQLException {
        String sql = "INSERT INTO Issue (ScanId, FileName, LineNumber, RuleName, Severity, Message, Suggestion) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (Warning warning : findings) {
                statement.setInt(1, scanId);
                statement.setString(2, warning.getFileName());
                statement.setInt(3, warning.getLineNumber());
                statement.setString(4, warning.getRuleName());
                statement.setString(5, warning.getSeverity().toString());
                statement.setString(6, warning.getMessage());
                statement.setString(7, warning.getSuggestion());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    /**
     * Loads all issues for the given scan as lightweight {@link IssueData} records.
     * Used by the baseline export service and regression comparisons.
     */
    public List<IssueData> findByScan(int scanId) throws SQLException {
        String sql = "SELECT FileName, LineNumber, RuleName, Severity, Message, Suggestion "
                + "FROM Issue WHERE ScanId = ? ORDER BY FileName, LineNumber";
        List<IssueData> result = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, scanId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new IssueData(
                            rs.getString("FileName"),
                            rs.getInt("LineNumber"),
                            rs.getString("RuleName"),
                            rs.getString("Severity"),
                            rs.getString("Message"),
                            rs.getString("Suggestion"),
                            null   // fingerprint not persisted in this schema version
                    ));
                }
            }
        }
        return result;
    }
}
