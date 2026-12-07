package com.cleancheck.application;

import com.cleancheck.analysis.Warning;
import com.cleancheck.database.DatabaseConnection;
import com.cleancheck.database.DatabaseInitializer;
import com.cleancheck.database.repository.IssueRepository;
import com.cleancheck.database.repository.ProjectRepository;
import com.cleancheck.database.service.IssueComparisonService;
import com.cleancheck.database.service.IssueData;
import com.cleancheck.database.service.ScanPersistenceService;
import com.cleancheck.quality.QualityScore;
import com.cleancheck.report.JsonReportExporter;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import static com.cleancheck.application.ApiHttpSupport.*;
import static com.cleancheck.application.ApiJsonCodec.quote;

/** HTTP handlers for analysis, saved scans, scan history, and regression comparisons. */
final class ScanApiHandlers {

    private ScanApiHandlers() {
    }

    static void handleAnalyze(HttpExchange exchange, Path project) throws IOException {
        try {
            AnalysisResult result = new ProjectAnalyzer().analyze(project);
            respond(exchange, HTTP_OK, JSON_UTF8, JsonReportExporter.toJson(result));
        } catch (IOException | RuntimeException ex) {
            System.err.println("CleanCheck Web analyze failed: " + safeErrorDetail(ex));
            respond(exchange, HTTP_INTERNAL_ERROR, JSON_UTF8,
                    "{\"error\":" + quote("Analysis failed. See server log for details.") + "}");
        }
    }

    static void handleCreateScan(HttpExchange exchange, Path project) throws IOException {
        try {
            AnalysisResult result = new ProjectAnalyzer().analyze(project);
            QualityScore quality = new QualityScore();
            List<Warning> findings = result.warnings();

            DatabaseInitializer.initializeDatabase();
            String projectName = project.getFileName() == null ? "CleanCheck" : project.getFileName().toString();
            int projectId = new ProjectRepository().saveProject(projectName, project.toString());
            int scanId = new ScanPersistenceService().save(
                    projectId,
                    quality.calculate(findings, result.totalSourceLines()),
                    findings.size(),
                    quality.countCritical(findings),
                    quality.countWarnings(findings),
                    quality.countInfo(findings),
                    findings);

            String json = addScanMetadata(JsonReportExporter.toJson(result), projectId, scanId, findings.size());
            respond(exchange, HTTP_CREATED, JSON_UTF8, json);
        } catch (IOException | SQLException | RuntimeException ex) {
            System.err.println("CleanCheck Web scan persistence failed: " + safeErrorDetail(ex));
            respond(exchange, HTTP_INTERNAL_ERROR, JSON_UTF8,
                    "{\"error\":" + quote("Scan could not be analyzed or saved.") + "}");
        }
    }

    static void handleGetScan(HttpExchange exchange, String scanIdText) throws IOException {
        final int scanId;
        try {
            scanId = parsePositiveId(scanIdText);
        } catch (NumberFormatException invalidId) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8, "{\"error\":\"Scan ID must be a positive integer.\"}");
            return;
        }

        try {
            DatabaseInitializer.initializeDatabase();
            StringBuilder json = readScanHeaderJson(scanId);
            if (json == null) {
                respond(exchange, HTTP_NOT_FOUND, JSON_UTF8, "{\"error\":\"Scan not found.\"}");
                return;
            }
            appendScanIssues(json, new IssueRepository().findByScan(scanId));
            respond(exchange, HTTP_OK, JSON_UTF8, json.toString());
        } catch (IOException | SQLException | RuntimeException ex) {
            System.err.println("CleanCheck Web scan lookup failed: " + safeErrorDetail(ex));
            respond(exchange, HTTP_INTERNAL_ERROR, JSON_UTF8, "{\"error\":\"Scan could not be loaded.\"}");
        }
    }

    static void handleProjectScanHistory(HttpExchange exchange, String projectIdText) throws IOException {
        final int projectId;
        try {
            projectId = parsePositiveId(projectIdText);
        } catch (NumberFormatException invalidId) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8, "{\"error\":\"Project ID must be a positive integer.\"}");
            return;
        }

        try {
            DatabaseInitializer.initializeDatabase();
            String json;
            try (Connection connection = DatabaseConnection.getConnection()) {
                String projectName = lookupProjectName(connection, projectId);
                if (projectName == null) {
                    respond(exchange, HTTP_NOT_FOUND, JSON_UTF8, "{\"error\":\"Project not found.\"}");
                    return;
                }
                json = readScanHistoryJson(connection, projectId, projectName);
            }
            respond(exchange, HTTP_OK, JSON_UTF8, json);
        } catch (IOException | SQLException | RuntimeException ex) {
            System.err.println("CleanCheck Web scan history lookup failed: " + safeErrorDetail(ex));
            respond(exchange, HTTP_INTERNAL_ERROR, JSON_UTF8, "{\"error\":\"Scan history could not be loaded.\"}");
        }
    }

    static void handleCompareScans(HttpExchange exchange, String idsText) throws IOException {
        String[] ids = idsText.split("/", -1);
        if (ids.length != 2) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8,
                    "{\"error\":\"Use /api/v1/scans/compare/{previousScanId}/{currentScanId}.\"}");
            return;
        }
        final int previousId;
        final int currentId;
        try {
            previousId = parsePositiveId(ids[0]);
            currentId = parsePositiveId(ids[1]);
            if (previousId == currentId) {
                throw new NumberFormatException("Scan IDs must be different.");
            }
        } catch (NumberFormatException invalidId) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8,
                    "{\"error\":\"Provide two different positive scan IDs.\"}");
            return;
        }

        try {
            DatabaseInitializer.initializeDatabase();
            StoredScan[] pair = loadComparableScans(previousId, currentId);
            StoredScan previous = pair[0];
            StoredScan current = pair[1];
            if (previous == null || current == null) {
                respond(exchange, HTTP_NOT_FOUND, JSON_UTF8, "{\"error\":\"One or both scans were not found.\"}");
                return;
            }
            if (previous.projectId() != current.projectId()) {
                respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8,
                        "{\"error\":\"Scans must belong to the same project.\"}");
                return;
            }

            IssueComparisonService.ComparisonResult changes =
                    new IssueComparisonService().compareScans(previousId, currentId);
            respond(exchange, HTTP_OK, JSON_UTF8, formatComparisonJson(previous, current, changes));
        } catch (IOException | SQLException | RuntimeException ex) {
            System.err.println("CleanCheck Web scan comparison failed: " + safeErrorDetail(ex));
            respond(exchange, HTTP_INTERNAL_ERROR, JSON_UTF8, "{\"error\":\"Scans could not be compared.\"}");
        }
    }

    static String lookupProjectName(Connection connection, int projectId) throws SQLException {
        try (PreparedStatement projectStatement = connection.prepareStatement(
                "SELECT ProjectName FROM Project WHERE ProjectId = ?")) {
            projectStatement.setInt(1, projectId);
            try (ResultSet projectRow = projectStatement.executeQuery()) {
                return projectRow.next() ? projectRow.getString("ProjectName") : null;
            }
        }
    }

    private static String addScanMetadata(String analysisJson, int projectId, int scanId, int totalIssues) {
        int objectEnd = analysisJson.lastIndexOf('}');
        if (objectEnd < 0) {
            throw new IllegalArgumentException("Analysis JSON is not an object.");
        }
        String analysis = analysisJson.substring(0, objectEnd).stripTrailing();
        return analysis + ",\n  \"totalIssues\": " + totalIssues
                + ",\n  \"projectId\": " + projectId
                + ",\n  \"scanId\": " + scanId + "\n}\n";
    }

    private static StringBuilder readScanHeaderJson(int scanId) throws SQLException {
        String sql = """
                SELECT s.ScanId, s.ProjectId, p.ProjectName, p.ProjectPath, s.ScanDate,
                       s.QualityScore, s.TotalIssues, s.CriticalCount, s.WarningCount, s.InfoCount
                FROM Scan s JOIN Project p ON p.ProjectId = s.ProjectId
                WHERE s.ScanId = ?
                """;
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, scanId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return null;
                }
                return new StringBuilder("{\n")
                        .append("  \"scanId\": ").append(row.getInt("ScanId")).append(",\n")
                        .append("  \"projectId\": ").append(row.getInt("ProjectId")).append(",\n")
                        .append("  \"projectName\": ").append(quote(row.getString("ProjectName"))).append(",\n")
                        .append("  \"projectPath\": ").append(quote(row.getString("ProjectPath"))).append(",\n")
                        .append("  \"scanDate\": ").append(quote(row.getString("ScanDate"))).append(",\n")
                        .append("  \"score\": ").append(row.getInt("QualityScore")).append(",\n")
                        .append("  \"totalIssues\": ").append(row.getInt("TotalIssues")).append(",\n")
                        .append("  \"critical\": ").append(row.getInt("CriticalCount")).append(",\n")
                        .append("  \"warning\": ").append(row.getInt("WarningCount")).append(",\n")
                        .append("  \"info\": ").append(row.getInt("InfoCount")).append(",\n")
                        .append("  \"issues\": [");
            }
        }
    }

    private static void appendScanIssues(StringBuilder json, List<IssueData> issues) {
        for (int i = 0; i < issues.size(); i++) {
            IssueData issue = issues.get(i);
            json.append(i == 0 ? "\n" : ",\n")
                    .append("    {\"file\": ").append(quote(issue.fileName()))
                    .append(", \"line\": ").append(issue.lineNumber())
                    .append(", \"rule\": ").append(quote(issue.ruleName()))
                    .append(", \"severity\": ").append(quote(issue.severity()))
                    .append(", \"message\": ").append(quote(issue.message()))
                    .append(", \"suggestion\": ").append(quote(issue.suggestion())).append("}");
        }
        json.append(issues.isEmpty() ? "]\n}\n" : "\n  ]\n}\n");
    }

    private static String readScanHistoryJson(Connection connection, int projectId, String projectName)
            throws SQLException {
        String scansSql = """
                SELECT ScanId, ScanDate, QualityScore, TotalIssues, CriticalCount, WarningCount, InfoCount
                FROM Scan WHERE ProjectId = ? ORDER BY ScanId DESC
                """;
        StringBuilder json = new StringBuilder("{\n")
                .append("  \"projectId\": ").append(projectId).append(",\n")
                .append("  \"projectName\": ").append(quote(projectName)).append(",\n")
                .append("  \"scans\": [");
        try (PreparedStatement scansStatement = connection.prepareStatement(scansSql)) {
            scansStatement.setInt(1, projectId);
            try (ResultSet scans = scansStatement.executeQuery()) {
                boolean first = true;
                while (scans.next()) {
                    json.append(first ? "\n" : ",\n");
                    first = false;
                    json.append("    {\"scanId\": ").append(scans.getInt("ScanId"))
                            .append(", \"scanDate\": ").append(quote(scans.getString("ScanDate")))
                            .append(", \"score\": ").append(scans.getInt("QualityScore"))
                            .append(", \"totalIssues\": ").append(scans.getInt("TotalIssues"))
                            .append(", \"critical\": ").append(scans.getInt("CriticalCount"))
                            .append(", \"warning\": ").append(scans.getInt("WarningCount"))
                            .append(", \"info\": ").append(scans.getInt("InfoCount")).append("}");
                }
                json.append(first ? "]\n}\n" : "\n  ]\n}\n");
            }
        }
        return json.toString();
    }

    private record StoredScan(int scanId, int projectId, int score, int totalIssues,
                              int critical, int warning, int info) {
    }

    private static StoredScan[] loadComparableScans(int previousId, int currentId) throws SQLException {
        String sql = """
                SELECT ScanId, ProjectId, QualityScore, TotalIssues, CriticalCount, WarningCount, InfoCount
                FROM Scan WHERE ScanId IN (?, ?)
                """;
        StoredScan previous = null;
        StoredScan current = null;
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, previousId);
            statement.setInt(2, currentId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    StoredScan scan = new StoredScan(rows.getInt("ScanId"), rows.getInt("ProjectId"),
                            rows.getInt("QualityScore"), rows.getInt("TotalIssues"),
                            rows.getInt("CriticalCount"), rows.getInt("WarningCount"), rows.getInt("InfoCount"));
                    if (scan.scanId() == previousId) {
                        previous = scan;
                    }
                    if (scan.scanId() == currentId) {
                        current = scan;
                    }
                }
            }
        }
        return new StoredScan[]{previous, current};
    }

    private static String formatComparisonJson(
            StoredScan previous,
            StoredScan current,
            IssueComparisonService.ComparisonResult changes
    ) {
        return """
                {
                  "projectId": %d,
                  "previousScanId": %d,
                  "currentScanId": %d,
                  "scoreChange": %d,
                  "totalIssuesChange": %d,
                  "criticalChange": %d,
                  "warningChange": %d,
                  "infoChange": %d,
                  "newIssues": %d,
                  "resolvedIssues": %d,
                  "unchangedIssues": %d,
                  "movedIssues": %d,
                  "changedIssues": %d,
                  "newCriticalIssues": %d
                }
                """.formatted(previous.projectId(), previous.scanId(), current.scanId(),
                current.score() - previous.score(), current.totalIssues() - previous.totalIssues(),
                current.critical() - previous.critical(), current.warning() - previous.warning(),
                current.info() - previous.info(), changes.getNewIssues(), changes.getResolvedIssues(),
                changes.getUnchangedIssues(), changes.getMovedIssues(), changes.getChangedIssues(),
                changes.getNewCriticalIssues());
    }
}
