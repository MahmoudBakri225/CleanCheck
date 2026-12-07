package com.cleancheck.application;

import com.cleancheck.database.DatabaseConnection;
import com.cleancheck.database.DatabaseInitializer;
import com.cleancheck.database.repository.ScanRepository;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static com.cleancheck.application.ApiHttpSupport.*;
import static com.cleancheck.application.ApiJsonCodec.quote;

/** HTTP handlers for creating, inspecting, updating, and clearing project baselines. */
final class BaselineApiHandlers {

    private BaselineApiHandlers() {
    }

    static void handleGetProjectBaseline(HttpExchange exchange, String projectIdText) throws IOException {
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
                String projectName = ScanApiHandlers.lookupProjectName(connection, projectId);
                if (projectName == null) {
                    respond(exchange, HTTP_NOT_FOUND, JSON_UTF8, "{\"error\":\"Project not found.\"}");
                    return;
                }
                json = readBaselineJson(connection, projectId, projectName);
            }
            respond(exchange, HTTP_OK, JSON_UTF8, json);
        } catch (IOException | SQLException | RuntimeException ex) {
            System.err.println("CleanCheck Web baseline lookup failed: " + safeErrorDetail(ex));
            respond(exchange, HTTP_INTERNAL_ERROR, JSON_UTF8,
                    "{\"error\":\"Project baseline could not be loaded.\"}");
        }
    }

    static void handleSetProjectBaseline(HttpExchange exchange, String projectIdText) throws IOException {
        final int projectId;
        try {
            projectId = parsePositiveId(projectIdText);
        } catch (NumberFormatException invalidId) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8, "{\"error\":\"Project ID must be a positive integer.\"}");
            return;
        }
        int scanId = readScanIdBody(exchange);
        if (scanId < 0) {
            return;
        }
        try {
            DatabaseInitializer.initializeDatabase();
            if (!new ScanRepository().setBaseline(projectId, scanId)) {
                respond(exchange, HTTP_NOT_FOUND, JSON_UTF8,
                        "{\"error\":\"Project or scan not found for this project.\"}");
                return;
            }
            respond(exchange, HTTP_OK, JSON_UTF8,
                    "{\"projectId\":" + projectId + ",\"baselineScanId\":" + scanId + ",\"updated\":true}");
        } catch (IOException | SQLException | RuntimeException ex) {
            System.err.println("CleanCheck Web baseline update failed: " + safeErrorDetail(ex));
            respond(exchange, HTTP_INTERNAL_ERROR, JSON_UTF8,
                    "{\"error\":\"Project baseline could not be updated.\"}");
        }
    }

    static void handlePatchProjectBaseline(HttpExchange exchange, String projectIdText) throws IOException {
        final int projectId;
        try {
            projectId = parsePositiveId(projectIdText);
        } catch (NumberFormatException invalidId) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8, "{\"error\":\"Project ID must be a positive integer.\"}");
            return;
        }
        int scanId = readScanIdBody(exchange);
        if (scanId < 0) {
            return;
        }
        try {
            DatabaseInitializer.initializeDatabase();
            if (!new ScanRepository().updateBaseline(projectId, scanId)) {
                respond(exchange, HTTP_NOT_FOUND, JSON_UTF8,
                        "{\"error\":\"Baseline not found, or scan does not belong to this project. Use PUT to create a baseline.\"}");
                return;
            }
            respond(exchange, HTTP_OK, JSON_UTF8,
                    "{\"projectId\":" + projectId + ",\"baselineScanId\":" + scanId + ",\"updated\":true}");
        } catch (IOException | SQLException | RuntimeException ex) {
            System.err.println("CleanCheck Web baseline patch failed: " + safeErrorDetail(ex));
            respond(exchange, HTTP_INTERNAL_ERROR, JSON_UTF8,
                    "{\"error\":\"Project baseline could not be updated.\"}");
        }
    }

    static void handleDeleteProjectBaseline(HttpExchange exchange, String projectIdText) throws IOException {
        final int projectId;
        try {
            projectId = parsePositiveId(projectIdText);
        } catch (NumberFormatException invalidId) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8, "{\"error\":\"Project ID must be a positive integer.\"}");
            return;
        }
        try {
            DatabaseInitializer.initializeDatabase();
            if (!new ScanRepository().deleteBaseline(projectId)) {
                respond(exchange, HTTP_NOT_FOUND, JSON_UTF8, "{\"error\":\"Baseline not found.\"}");
                return;
            }
            respondNoContent(exchange);
        } catch (IOException | SQLException | RuntimeException ex) {
            System.err.println("CleanCheck Web baseline delete failed: " + safeErrorDetail(ex));
            respond(exchange, HTTP_INTERNAL_ERROR, JSON_UTF8,
                    "{\"error\":\"Project baseline could not be deleted.\"}");
        }
    }

    private static String readBaselineJson(Connection connection, int projectId, String projectName)
            throws SQLException {
        String baselineSql = """
                SELECT b.ScanId, s.ScanDate, s.QualityScore, s.TotalIssues
                FROM Baseline b JOIN Scan s ON s.ScanId = b.ScanId
                WHERE b.ProjectId = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(baselineSql)) {
            statement.setInt(1, projectId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return """
                            {
                              "projectId": %d,
                              "projectName": %s,
                              "baseline": null
                            }
                            """.formatted(projectId, quote(projectName));
                }
                return """
                        {
                          "projectId": %d,
                          "projectName": %s,
                          "baseline": {
                            "scanId": %d,
                            "scanDate": %s,
                            "score": %d,
                            "totalIssues": %d
                          }
                        }
                        """.formatted(projectId, quote(projectName), row.getInt("ScanId"),
                        quote(row.getString("ScanDate")), row.getInt("QualityScore"), row.getInt("TotalIssues"));
            }
        }
    }
}
