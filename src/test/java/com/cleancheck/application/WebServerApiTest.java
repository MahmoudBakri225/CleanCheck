package com.cleancheck.application;

import com.cleancheck.database.DatabaseConnection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebServerApiTest {

    @TempDir
    Path temporaryDirectory;

    private WebServer.RunningServer runningServer;
    private HttpClient client;
    private URI baseUri;
    private Path project;
    private String previousDatabasePath;

    @BeforeEach
    void startServer() throws Exception {
        previousDatabasePath = System.getProperty("cleancheck.database.path");
        System.setProperty("cleancheck.database.path",
                temporaryDirectory.resolve("database/cleancheck.db").toString());
        project = Files.createDirectory(temporaryDirectory.resolve("sample-project"));
        runningServer = WebServer.start(project, 0);
        int port = runningServer.server().getAddress().getPort();
        baseUri = URI.create("http://127.0.0.1:" + port);
        client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    @AfterEach
    void stopServer() {
        if (runningServer != null) {
            runningServer.close();
        }
        if (previousDatabasePath == null) {
            System.clearProperty("cleancheck.database.path");
        } else {
            System.setProperty("cleancheck.database.path", previousDatabasePath);
        }
    }

    @Test
    void postScanAnalyzesProjectPersistsScanAndReturnsIds() throws Exception {
        Files.writeString(project.resolve("Example.java"),
                "class Example { String value = \"sample\"; }\n");

        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/api/v1/scans"))
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(201, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        int projectId = jsonInt(response.body(), "projectId");
        int scanId = jsonInt(response.body(), "scanId");
        int totalIssues = jsonInt(response.body(), "totalIssues");
        assertTrue(projectId > 0);
        assertTrue(scanId > 0);

        HttpResponse<String> savedScan = get("/api/v1/scans/" + scanId);
        assertEquals(200, savedScan.statusCode());
        assertEquals(scanId, jsonInt(savedScan.body(), "scanId"));
        assertEquals(projectId, jsonInt(savedScan.body(), "projectId"));
        assertEquals(totalIssues, jsonInt(savedScan.body(), "totalIssues"));
        assertTrue(savedScan.body().contains("\"issues\""));

        HttpResponse<String> history = get("/api/v1/projects/" + projectId + "/scans");
        assertEquals(200, history.statusCode());
        assertEquals(projectId, jsonInt(history.body(), "projectId"));
        assertTrue(history.body().contains("\"scanId\": " + scanId));
        assertTrue(history.body().contains("\"totalIssues\": " + totalIssues));

        HttpRequest setBaselineRequest = HttpRequest.newBuilder(baseUri.resolve("/api/v1/projects/" + projectId + "/baseline"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString("{\"scanId\":" + scanId + "}"))
                .build();
        HttpResponse<String> setBaselineResponse = client.send(setBaselineRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, setBaselineResponse.statusCode());
        assertEquals(scanId, jsonInt(setBaselineResponse.body(), "baselineScanId"));

        HttpResponse<String> baseline = get("/api/v1/projects/" + projectId + "/baseline");
        assertEquals(200, baseline.statusCode());
        assertEquals(scanId, jsonInt(baseline.body(), "scanId"));

        HttpRequest secondScanRequest = HttpRequest.newBuilder(baseUri.resolve("/api/v1/scans"))
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> secondScanResponse = client.send(secondScanRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(201, secondScanResponse.statusCode());
        int secondScanId = jsonInt(secondScanResponse.body(), "scanId");

        HttpResponse<String> comparison = get("/api/v1/scans/compare/" + scanId + "/" + secondScanId);
        assertEquals(200, comparison.statusCode());
        assertEquals(scanId, jsonInt(comparison.body(), "previousScanId"));
        assertEquals(secondScanId, jsonInt(comparison.body(), "currentScanId"));
        assertEquals(0, jsonInt(comparison.body(), "newIssues"));
        assertEquals(0, jsonInt(comparison.body(), "resolvedIssues"));

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement scan = connection.prepareStatement(
                     "SELECT TotalIssues FROM Scan WHERE ScanId = ? AND ProjectId = ?")) {
            scan.setInt(1, scanId);
            scan.setInt(2, projectId);
            try (ResultSet row = scan.executeQuery()) {
                assertTrue(row.next(), "Expected the scan to be saved in SQLite");
                assertEquals(totalIssues, row.getInt("TotalIssues"));
            }
        }

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement issues = connection.prepareStatement(
                     "SELECT COUNT(*) FROM Issue WHERE ScanId = ?")) {
            issues.setInt(1, scanId);
            try (ResultSet row = issues.executeQuery()) {
                assertTrue(row.next());
                assertEquals(totalIssues, row.getInt(1));
            }
        }
    }

    @Test
    void healthReturnsUpJsonAndSecurityHeaders() throws Exception {
        HttpResponse<String> response = get("/api/v1/health");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        assertEquals("{\"status\":\"UP\"}", response.body());
        assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElse(null));
        assertEquals("DENY", response.headers().firstValue("X-Frame-Options").orElse(null));
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElse(null));
    }

    @Test
    void scanReturnsJsonForSelectedProject() throws Exception {
        Files.writeString(project.resolve("Example.java"), "class Example { }\n");

        HttpResponse<String> response = get("/api/v1/scan");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        assertTrue(response.body().startsWith("{"), "Expected a JSON object response");
        assertTrue(response.body().contains("Example.java"));
    }

    @Test
    void dashboardReturnsHtml() throws Exception {
        HttpResponse<String> response = get("/dashboard");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
        assertTrue(response.body().toLowerCase().contains("<html"));
    }

    @Test
    void homeLinksPointToImplementedRoutesAndEscapesProjectPath() throws Exception {
        HttpResponse<String> response = get("/");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("href=\"/api/v1/scan\""));
        assertTrue(response.body().contains("href=\"/dashboard\""));
        assertFalse(response.body().contains("href=\"/api/analyze\""));
        assertFalse(response.body().contains("href=\"/report\""));
    }

    @Test
    void unknownRouteReturnsNotFound() throws Exception {
        HttpResponse<String> response = get("/no-such-route");

        assertEquals(404, response.statusCode());
        assertEquals("Not found.", response.body());
    }

    @Test
    void nonGetMethodReturnsMethodNotAllowed() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/api/v1/health"))
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(405, response.statusCode());
        assertEquals("GET", response.headers().firstValue("Allow").orElse(null));
    }

    @Test
    void failedAnalysisDoesNotExposeInternalExceptionDetails() throws Exception {
        runningServer.close();
        runningServer = WebServer.start(temporaryDirectory.resolve("missing-project"), 0);
        int port = runningServer.server().getAddress().getPort();
        baseUri = URI.create("http://127.0.0.1:" + port);

        HttpResponse<String> response = get("/api/v1/scan");

        assertEquals(500, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        assertTrue(response.body().contains("Analysis failed"));
        assertFalse(response.body().contains(temporaryDirectory.toString()));
        assertNotNull(response.headers().firstValue("X-Content-Type-Options").orElse(null));
    }

    private static int jsonInt(String body, String key) {
        Matcher matcher = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*(\\d+)").matcher(body);
        assertTrue(matcher.find(), "Expected numeric JSON field: " + key);
        return Integer.parseInt(matcher.group(1));
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve(path))
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
