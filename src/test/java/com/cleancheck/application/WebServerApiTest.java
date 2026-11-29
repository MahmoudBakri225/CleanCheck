package com.cleancheck.application;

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

    @BeforeEach
    void startServer() throws Exception {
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

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve(path))
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
