package com.cleancheck.application;

import com.cleancheck.database.DatabaseConnection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebServerApiTest {

    @TempDir
    Path temporaryDirectory;

    private WebServer.RunningServer runningServer;
    private HttpClient client;
    private URI baseUri;
    private Path project;
    private String previousDatabasePath;
    private String previousAuthUsername;
    private String previousAuthPassword;
    private String accessToken;

    @BeforeEach
    void startServer() throws Exception {
        previousDatabasePath = System.getProperty("cleancheck.database.path");
        previousAuthUsername = System.getProperty("cleancheck.api.username");
        previousAuthPassword = System.getProperty("cleancheck.api.password");
        System.setProperty("cleancheck.api.username", "cleancheck-test-user");
        System.setProperty("cleancheck.api.password", "test-password-12345");
        System.setProperty("cleancheck.database.path",
                temporaryDirectory.resolve("database/cleancheck.db").toString());
        project = Files.createDirectory(temporaryDirectory.resolve("sample-project"));
        runningServer = WebServer.start(project, 0);
        int port = runningServer.server().getAddress().getPort();
        baseUri = URI.create("http://127.0.0.1:" + port);
        client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        accessToken = login();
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
        restoreProperty("cleancheck.api.username", previousAuthUsername);
        restoreProperty("cleancheck.api.password", previousAuthPassword);
    }

    private static void restoreProperty(String name, String value) {
        if (value == null) System.clearProperty(name);
        else System.setProperty(name, value);
    }

    private String login() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/api/v1/auth/login"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"cleancheck-test-user\",\"password\":\"test-password-12345\"}"))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        Matcher matcher = Pattern.compile("\"accessToken\"\\s*:\\s*\"([^\"]+)\"").matcher(response.body());
        assertTrue(matcher.find(), "Login response should include an access token");
        return matcher.group(1);
    }

    @Test
    // Purpose: checks scan creation, SQLite persistence, history, baseline, and comparison in one API workflow.
    void postScanAnalyzesProjectPersistsScanAndReturnsIds() throws Exception {
        Files.writeString(project.resolve("Example.java"),
                "class Example { String value = \"sample\"; }\n");

        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/api/v1/scans"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + accessToken)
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
                .header("Authorization", "Bearer " + accessToken)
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
                .header("Authorization", "Bearer " + accessToken)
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
    // Purpose: verifies the health endpoint and the security headers returned to clients.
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
    @org.junit.jupiter.api.DisplayName("[TC-051] Local web server binds only to loopback")
    void webServerBindsToLoopbackAddress() {
        assertEquals("127.0.0.1", runningServer.server().getAddress().getAddress().getHostAddress());
    }

    @Test
    @org.junit.jupiter.api.DisplayName("[TC-052] Occupied port returns a clear startup failure")
    void occupiedWebServerPortIsRejected() {
        int occupiedPort = runningServer.server().getAddress().getPort();
        assertThrows(java.io.IOException.class, () -> WebServer.start(project, occupiedPort));
        assertEquals(occupiedPort, runningServer.server().getAddress().getPort(),
                "The existing server should remain bound after the collision.");
    }

    @Test
    // Purpose: checks that the scan endpoint analyzes the configured project and responds with JSON.
    void scanReturnsJsonForSelectedProject() throws Exception {
        Files.writeString(project.resolve("Example.java"), "class Example { }\n");

        HttpResponse<String> response = get("/api/v1/scan");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        assertTrue(response.body().startsWith("{"), "Expected a JSON object response");
        assertTrue(response.body().contains("Example.java"));
    }

    @Test
    // Purpose: verifies the dashboard route returns an HTML page.
    void dashboardReturnsHtml() throws Exception {
        HttpResponse<String> response = get("/dashboard");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
        assertTrue(response.body().toLowerCase().contains("<html"));
    }

    @Test
    // Purpose: checks that the home page links only to implemented routes and safely handles the project path.
    void homeLinksPointToImplementedRoutesAndEscapesProjectPath() throws Exception {
        HttpResponse<String> response = get("/");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("href=\"/api/v1/scan\""));
        assertTrue(response.body().contains("href=\"/dashboard\""));
        assertFalse(response.body().contains("href=\"/api/analyze\""));
        assertFalse(response.body().contains("href=\"/report\""));
    }

    @Test
    // Purpose: verifies an unknown URL returns a clear 404 response.
    void unknownRouteReturnsNotFound() throws Exception {
        HttpResponse<String> response = get("/no-such-route");

        assertEquals(404, response.statusCode());
        assertEquals("Not found.", response.body());
    }

    @Test
    // Purpose: ensures unsupported HTTP methods are rejected and the server advertises GET as allowed.
    void nonGetMethodReturnsMethodNotAllowed() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/api/v1/health"))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + accessToken)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(405, response.statusCode());
        assertEquals("GET", response.headers().firstValue("Allow").orElse(null));
    }

    @Test
    // Purpose: ensures internal analysis exceptions are hidden behind a safe error response.
    void failedAnalysisDoesNotExposeInternalExceptionDetails() throws Exception {
        runningServer.close();
        runningServer = WebServer.start(temporaryDirectory.resolve("missing-project"), 0);
        int port = runningServer.server().getAddress().getPort();
        baseUri = URI.create("http://127.0.0.1:" + port);
        accessToken = login();

        HttpResponse<String> response = get("/api/v1/scan");

        assertEquals(500, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        assertTrue(response.body().contains("Analysis failed"));
        assertFalse(response.body().contains(temporaryDirectory.toString()));
        assertNotNull(response.headers().firstValue("X-Content-Type-Options").orElse(null));
    }

    @Test
    // Purpose: checks that ?project= lets the web UI analyze another folder while the default project stays available.
    void scanCanAnalyzeAnotherProjectFolder() throws Exception {
        Path other = Files.createDirectory(temporaryDirectory.resolve("other-project"));
        Files.writeString(other.resolve("OtherOne.java"), "class OtherOne { }\n");
        String encoded = URLEncoder.encode(other.toString(), StandardCharsets.UTF_8);

        HttpResponse<String> response = get("/api/v1/scan?project=" + encoded);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("OtherOne.java"));
    }

    @Test
    // Purpose: ensures a project folder that does not exist is rejected without echoing the path back.
    void scanRejectsMissingProjectFolder() throws Exception {
        String missing = temporaryDirectory.resolve("no-such-project").toString();
        String encoded = URLEncoder.encode(missing, StandardCharsets.UTF_8);

        HttpResponse<String> response = get("/api/v1/scan?project=" + encoded);

        assertEquals(400, response.statusCode());
        assertFalse(response.body().contains(temporaryDirectory.toString()));
    }

    @Test
    // Purpose: verifies the home page offers a form for choosing another project folder.
    void homePageOffersProjectFolderForm() throws Exception {
        HttpResponse<String> response = get("/");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("name=\"project\""));
    }

    @Test
    // Purpose: ensures unknown routes return 404 even when the HTTP method is POST, and API 405s use JSON.
    void unknownPostRouteReturnsNotFoundAndApiMethodRejectionsUseJson() throws Exception {
        HttpRequest postUnknown = HttpRequest.newBuilder(baseUri.resolve("/no-such-route"))
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> unknownWeb = client.send(postUnknown, HttpResponse.BodyHandlers.ofString());
        assertEquals(404, unknownWeb.statusCode());

        HttpRequest postUnknownApi = HttpRequest.newBuilder(baseUri.resolve("/api/v1/no-such-route"))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + accessToken)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> unknownApi = client.send(postUnknownApi, HttpResponse.BodyHandlers.ofString());
        assertEquals(404, unknownApi.statusCode());
        assertTrue(unknownApi.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));

        HttpResponse<String> wrongMethodScans = get("/api/v1/scans");
        assertEquals(405, wrongMethodScans.statusCode());
        assertEquals("POST", wrongMethodScans.headers().firstValue("Allow").orElse(null));
        assertTrue(wrongMethodScans.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
    }

    @Test
    // Purpose: verifies logout revokes the bearer token and 204 responses carry security headers.
    void logoutRevokesTokenAndNoContentIncludesSecurityHeaders() throws Exception {
        HttpRequest logout = HttpRequest.newBuilder(baseUri.resolve("/api/v1/auth/logout"))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + accessToken)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> logoutResponse = client.send(logout, HttpResponse.BodyHandlers.ofString());

        assertEquals(204, logoutResponse.statusCode());
        assertEquals("nosniff", logoutResponse.headers().firstValue("X-Content-Type-Options").orElse(null));
        assertEquals("DENY", logoutResponse.headers().firstValue("X-Frame-Options").orElse(null));
        assertEquals("no-referrer", logoutResponse.headers().firstValue("Referrer-Policy").orElse(null));
        assertEquals("no-store", logoutResponse.headers().firstValue("Cache-Control").orElse(null));

        HttpResponse<String> afterLogout = get("/api/v1/auth/me");
        assertEquals(401, afterLogout.statusCode());
    }

    @Test
    // Purpose: ensures login field parsing cannot be tricked by embedded key names in another JSON string.
    void loginIgnoresEmbeddedFieldNamesInsideOtherStrings() throws Exception {
        HttpRequest trickyLogin = HttpRequest.newBuilder(baseUri.resolve("/api/v1/auth/login"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"password\":\"\\\"username\\\":\\\"fake\\\"\",\"username\":\"cleancheck-test-user\"}"))
                .build();
        HttpResponse<String> response = client.send(trickyLogin, HttpResponse.BodyHandlers.ofString());
        assertEquals(401, response.statusCode());

        HttpRequest validWithKeyTextInPassword = HttpRequest.newBuilder(baseUri.resolve("/api/v1/auth/login"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"note\":\"\\\"username\\\":\\\"other\\\"\",\"username\":\"cleancheck-test-user\",\"password\":\"test-password-12345\"}"))
                .build();
        HttpResponse<String> validResponse = client.send(validWithKeyTextInPassword, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, validResponse.statusCode());
    }

    @Test
    // Purpose: ensures 503 explains the 12-character password minimum when API password is too short.
    void shortApiPasswordReturns503WithClearRequirement() throws Exception {
        runningServer.close();
        System.setProperty("cleancheck.api.password", "short");
        runningServer = WebServer.start(project, 0);
        baseUri = URI.create("http://127.0.0.1:" + runningServer.server().getAddress().getPort());

        HttpRequest loginAttempt = HttpRequest.newBuilder(baseUri.resolve("/api/v1/auth/login"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"cleancheck-test-user\",\"password\":\"short\"}"))
                .build();
        HttpResponse<String> response = client.send(loginAttempt, HttpResponse.BodyHandlers.ofString());
        assertEquals(503, response.statusCode());
        assertTrue(response.body().contains("12 characters"));
    }

    @Test
    // Purpose: verifies the upgraded Web UI renders the interactive API workspace and escapes unsafe query input.
    void homePageIncludesInteractiveApiWorkspaceAndEscapesProjectParam() throws Exception {
        HttpResponse<String> ok = get("/");
        assertEquals(200, ok.statusCode());
        assertTrue(ok.body().contains("API Authentication"));
        assertTrue(ok.body().contains("Live Code Analysis"));
        assertTrue(ok.body().contains("REST API Endpoints"));

        String encoded = URLEncoder.encode("<script>alert(1)</script>", StandardCharsets.UTF_8);
        HttpResponse<String> invalid = get("/?project=" + encoded);
        assertEquals(400, invalid.statusCode());
        assertFalse(invalid.body().contains("<script>alert(1)</script>"));
        assertTrue(invalid.body().contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
    }

    @Test
    // Purpose: verifies the public OpenAPI 3.0.3 schema route and rejects non-GET methods on it.
    void openApiSpecIsPubliclyReadableAndMethodRestricted() throws Exception {
        HttpRequest getSpec = HttpRequest.newBuilder(baseUri.resolve("/api/v1/openapi.json"))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        HttpResponse<String> response = client.send(getSpec, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        assertTrue(response.body().contains("\"openapi\": \"3.0.3\""));
        assertTrue(response.body().contains("/api/v1/scans/compare/{previousScanId}/{currentScanId}"));

        HttpRequest postSpec = HttpRequest.newBuilder(baseUri.resolve("/api/v1/openapi.json"))
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> wrongMethod = client.send(postSpec, HttpResponse.BodyHandlers.ofString());
        assertEquals(405, wrongMethod.statusCode());
        assertEquals("GET", wrongMethod.headers().firstValue("Allow").orElse(null));
    }

    private static int jsonInt(String body, String key) {
        Matcher matcher = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*(\\d+)").matcher(body);
        assertTrue(matcher.find(), "Expected numeric JSON field: " + key);
        return Integer.parseInt(matcher.group(1));
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve(path))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + accessToken)
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
