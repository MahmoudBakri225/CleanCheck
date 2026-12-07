package com.cleancheck.application;

import com.cleancheck.report.HtmlReportGenerator;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.cleancheck.application.ApiHttpSupport.*;
import static com.cleancheck.application.ApiJsonCodec.quote;

/**
 * Minimal local web UI and REST API bound to {@code 127.0.0.1} only (not reachable from other
 * machines). Serves the interactive Web Console on {@code /}, OpenAPI 3.0 spec on
 * {@code /api/v1/openapi.json}, standalone HTML report on {@code /dashboard}, and authenticated
 * JSON endpoints under {@code /api/v1/}.
 */
public final class WebServer {

    private static final int DEFAULT_PORT = 8080;
    private static final int WORKER_THREADS = 4;
    private static final int QUEUE_CAPACITY = 32;
    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;
    private static final String BASELINE_SUFFIX = "/baseline";
    private static final String PROJECTS_PREFIX = "/api/v1/projects/";

    private WebServer() {
    }

    public static void main(String[] args) throws IOException {
        int port = DEFAULT_PORT;
        if (args.length == 0) {
            System.err.println("Usage: WebServer <project-folder> [port]");
            return;
        }
        Path defaultProject = Path.of(args[0]).toAbsolutePath().normalize();
        if (args.length > 1) {
            try {
                port = parsePositiveId(args[1]);
                if (port > MAX_TCP_PORT) {
                    throw new NumberFormatException("Port must be <= " + MAX_TCP_PORT + ".");
                }
            } catch (NumberFormatException invalidPort) {
                System.err.println("Invalid port '" + args[1] + "'. Use a number between 1 and " + MAX_TCP_PORT + ".");
                System.exit(2);
                return;
            }
        }

        RunningServer running = start(defaultProject, port);
        Runtime.getRuntime().addShutdownHook(new Thread(running::close, "cleancheck-web-shutdown"));
        printStartupBanner(running.server().getAddress().getPort(), defaultProject);
    }

    private static void printStartupBanner(int actualPort, Path defaultProject) {
        System.out.println("CleanCheck Web UI: http://127.0.0.1:" + actualPort + "/");
        System.out.println("Project:           " + defaultProject);
        System.out.println("OpenAPI:           http://127.0.0.1:" + actualPort + "/api/v1/openapi.json");
        System.out.println("Health:            http://127.0.0.1:" + actualPort + "/api/v1/health");
        System.out.println("Report:            http://127.0.0.1:" + actualPort + "/dashboard");
    }

    static RunningServer start(Path project, int port) throws IOException {
        Path normalizedProject = project.toAbsolutePath().normalize();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        AtomicInteger workerNumber = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                WORKER_THREADS, WORKER_THREADS, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                task -> {
                    Thread worker = new Thread(task, "cleancheck-web-" + workerNumber.incrementAndGet());
                    worker.setDaemon(true);
                    return worker;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
        server.setExecutor(executor);
        DashboardCaches dashboardCaches = new DashboardCaches();
        ApiAuthManager authManager = new ApiAuthManager();
        server.createContext("/", exchange -> route(exchange, normalizedProject, dashboardCaches, authManager));
        try {
            server.start();
            return new RunningServer(server, executor);
        } catch (RuntimeException failure) {
            executor.shutdownNow();
            server.stop(0);
            throw failure;
        }
    }

    record RunningServer(HttpServer server, ThreadPoolExecutor executor) implements AutoCloseable {
        @Override
        public void close() {
            server.stop(0);
            executor.shutdownNow();
        }
    }

    private static void route(
            HttpExchange exchange,
            Path project,
            DashboardCaches dashboardCaches,
            ApiAuthManager authManager
    ) throws IOException {
        if (!isLocalHost(exchange.getRequestHeaders().getFirst("Host"))) {
            respond(exchange, HTTP_FORBIDDEN, TEXT_UTF8, "Only local Host values are accepted.");
            return;
        }
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        if (handlePublicEndpoint(exchange, path, method, authManager)) {
            return;
        }
        if (path.startsWith("/api/v1/")) {
            routeApiWithAuth(exchange, project, authManager, path, method);
            return;
        }
        routeWebUi(exchange, project, dashboardCaches, path, method);
    }

    private static boolean handlePublicEndpoint(
            HttpExchange exchange,
            String path,
            String method,
            ApiAuthManager authManager
    ) throws IOException {
        if ("/api/v1/health".equals(path)) {
            if (!"GET".equals(method)) {
                respondMethodNotAllowed(exchange, "GET", true);
            } else {
                respond(exchange, HTTP_OK, JSON_UTF8, "{\"status\":\"UP\"}");
            }
            return true;
        }
        if ("/api/v1/openapi.json".equals(path)) {
            if (!"GET".equals(method)) {
                respondMethodNotAllowed(exchange, "GET", true);
            } else {
                respond(exchange, HTTP_OK, JSON_UTF8, OpenApiSpec.json());
            }
            return true;
        }
        if ("/api/v1/auth/login".equals(path)) {
            if (!"POST".equals(method)) {
                respondMethodNotAllowed(exchange, "POST", true);
            } else {
                handleLogin(exchange, authManager);
            }
            return true;
        }
        return false;
    }

    private static void routeWebUi(
            HttpExchange exchange,
            Path project,
            DashboardCaches dashboardCaches,
            String path,
            String method
    ) throws IOException {
        if ("/".equals(path)) {
            if (!"GET".equals(method)) {
                respondMethodNotAllowed(exchange, "GET", false);
                return;
            }
            handleHome(exchange, project);
            return;
        }
        if ("/dashboard".equals(path)) {
            if (!"GET".equals(method)) {
                respondMethodNotAllowed(exchange, "GET", false);
                return;
            }
            Path selected = requireProject(exchange, project);
            if (selected != null) {
                handleReport(exchange, dashboardCaches.forProject(selected));
            }
            return;
        }
        respond(exchange, HTTP_NOT_FOUND, TEXT_UTF8, "Not found.");
    }

    private static void routeApiWithAuth(
            HttpExchange exchange,
            Path project,
            ApiAuthManager authManager,
            String path,
            String method
    ) throws IOException {
        if (!authManager.isConfigured()) {
            respond(exchange, HTTP_SERVICE_UNAVAILABLE, JSON_UTF8,
                    "{\"error\":\"API authentication is not configured. Set CLEANCHECK_API_USERNAME and CLEANCHECK_API_PASSWORD (at least 12 characters).\"}");
            return;
        }
        ApiAuthManager.Principal principal = authManager.authenticate(exchange.getRequestHeaders().getFirst("Authorization"));
        if (principal == null) {
            exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer realm=\"CleanCheck API\"");
            respond(exchange, HTTP_UNAUTHORIZED, JSON_UTF8, "{\"error\":\"Missing, invalid, or expired bearer token.\"}");
            return;
        }
        if (handleAuthRoutes(exchange, authManager, principal, path, method)) {
            return;
        }
        if (handleScanCollectionRoutes(exchange, project, path, method)) {
            return;
        }
        if (handleProjectAndScanItemRoutes(exchange, path, method)) {
            return;
        }
        respond(exchange, HTTP_NOT_FOUND, JSON_UTF8, "{\"error\":\"Not found.\"}");
    }

    private static boolean handleAuthRoutes(
            HttpExchange exchange,
            ApiAuthManager authManager,
            ApiAuthManager.Principal principal,
            String path,
            String method
    ) throws IOException {
        if ("/api/v1/auth/me".equals(path)) {
            if (!"GET".equals(method)) {
                respondMethodNotAllowed(exchange, "GET", true);
            } else {
                respond(exchange, HTTP_OK, JSON_UTF8,
                        "{\"username\":" + quote(principal.username()) + ",\"expiresAt\":" + principal.expiresAtEpochSecond() + "}");
            }
            return true;
        }
        if ("/api/v1/auth/logout".equals(path)) {
            if (!"POST".equals(method)) {
                respondMethodNotAllowed(exchange, "POST", true);
            } else {
                authManager.revoke(exchange.getRequestHeaders().getFirst("Authorization"));
                respondNoContent(exchange);
            }
            return true;
        }
        return false;
    }

    private static boolean handleScanCollectionRoutes(
            HttpExchange exchange,
            Path project,
            String path,
            String method
    ) throws IOException {
        if ("/api/v1/scans".equals(path)) {
            if (!"POST".equals(method)) {
                respondMethodNotAllowed(exchange, "POST", true);
                return true;
            }
            Path selected = requireProject(exchange, project);
            if (selected != null) {
                ScanApiHandlers.handleCreateScan(exchange, selected);
            }
            return true;
        }
        if ("/api/v1/scan".equals(path)) {
            if (!"GET".equals(method)) {
                respondMethodNotAllowed(exchange, "GET", true);
                return true;
            }
            Path selected = requireProject(exchange, project);
            if (selected != null) {
                ScanApiHandlers.handleAnalyze(exchange, selected);
            }
            return true;
        }
        return false;
    }

    private static boolean handleProjectAndScanItemRoutes(
            HttpExchange exchange,
            String path,
            String method
    ) throws IOException {
        if (path.startsWith(PROJECTS_PREFIX) && path.endsWith(BASELINE_SUFFIX)) {
            String projectId = path.substring(PROJECTS_PREFIX.length(), path.length() - BASELINE_SUFFIX.length());
            switch (method) {
                case "GET" -> BaselineApiHandlers.handleGetProjectBaseline(exchange, projectId);
                case "PUT" -> BaselineApiHandlers.handleSetProjectBaseline(exchange, projectId);
                case "PATCH" -> BaselineApiHandlers.handlePatchProjectBaseline(exchange, projectId);
                case "DELETE" -> BaselineApiHandlers.handleDeleteProjectBaseline(exchange, projectId);
                default -> respondMethodNotAllowed(exchange, "GET, PUT, PATCH, DELETE", true);
            }
            return true;
        }
        if (path.startsWith(PROJECTS_PREFIX) && path.endsWith("/scans")) {
            if (!"GET".equals(method)) {
                respondMethodNotAllowed(exchange, "GET", true);
                return true;
            }
            String projectId = path.substring(PROJECTS_PREFIX.length(), path.length() - "/scans".length());
            ScanApiHandlers.handleProjectScanHistory(exchange, projectId);
            return true;
        }
        if (path.startsWith("/api/v1/scans/compare/")) {
            if (!"GET".equals(method)) {
                respondMethodNotAllowed(exchange, "GET", true);
                return true;
            }
            ScanApiHandlers.handleCompareScans(exchange, path.substring("/api/v1/scans/compare/".length()));
            return true;
        }
        if (path.startsWith("/api/v1/scans/")) {
            if (!"GET".equals(method)) {
                respondMethodNotAllowed(exchange, "GET", true);
                return true;
            }
            ScanApiHandlers.handleGetScan(exchange, path.substring("/api/v1/scans/".length()));
            return true;
        }
        return false;
    }

    private static void handleLogin(HttpExchange exchange, ApiAuthManager authManager) throws IOException {
        if (!authManager.isConfigured()) {
            respond(exchange, HTTP_SERVICE_UNAVAILABLE, JSON_UTF8,
                    "{\"error\":\"API authentication is not configured. Set CLEANCHECK_API_USERNAME and CLEANCHECK_API_PASSWORD (at least 12 characters).\"}");
            return;
        }
        String json = readJsonBody(exchange);
        if (json == null) {
            return;
        }
        String username = ApiJsonCodec.jsonStringField(json, "username");
        String password = ApiJsonCodec.jsonStringField(json, "password");
        if (username == null || password == null) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8,
                    "{\"error\":\"JSON body must include username and password strings.\"}");
            return;
        }
        ApiAuthManager.IssuedToken token = authManager.login(username, password);
        if (token == null) {
            respond(exchange, HTTP_UNAUTHORIZED, JSON_UTF8, "{\"error\":\"Invalid username or password.\"}");
            return;
        }
        respond(exchange, HTTP_OK, JSON_UTF8,
                "{\"accessToken\":\"" + token.value() + "\",\"tokenType\":\"Bearer\",\"expiresIn\":" + token.expiresInSeconds() + "}");
    }

    private static void handleHome(HttpExchange exchange, Path defaultProject) throws IOException {
        ProjectChoice choice = chooseProject(exchange, defaultProject);
        Path project = choice.path();
        String query = choice.rawInput().isEmpty()
                ? ""
                : "?project=" + URLEncoder.encode(project.toString(), StandardCharsets.UTF_8);
        String html = WebUiPage.renderHome(project, query, choice.invalid(), choice.rawInput());
        respond(exchange, choice.invalid() ? HTTP_BAD_REQUEST : HTTP_OK, HTML_UTF8, html);
    }

    private record ProjectChoice(Path path, boolean invalid, String rawInput) {
    }

    private static ProjectChoice chooseProject(HttpExchange exchange, Path defaultProject) {
        String raw;
        try {
            raw = queryParam(exchange, "project");
        } catch (IllegalArgumentException malformed) {
            return new ProjectChoice(defaultProject, true, "");
        }
        if (raw == null || raw.isBlank()) {
            return new ProjectChoice(defaultProject, false, "");
        }
        String trimmed = raw.trim();
        Path chosen;
        try {
            chosen = Path.of(trimmed).toAbsolutePath().normalize();
        } catch (InvalidPathException invalidPath) {
            chosen = null;
        }
        if (chosen != null && Files.isDirectory(chosen)) {
            return new ProjectChoice(chosen, false, trimmed);
        }
        return new ProjectChoice(defaultProject, true, trimmed);
    }

    private static Path requireProject(HttpExchange exchange, Path defaultProject) throws IOException {
        ProjectChoice choice = chooseProject(exchange, defaultProject);
        if (choice.invalid()) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8,
                    "{\"error\":" + quote("Project folder was not found. Use the full path of an existing folder.") + "}");
            return null;
        }
        return choice.path();
    }

    private static String queryParam(HttpExchange exchange, String name) {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            int equals = pair.indexOf('=');
            String key = equals < 0 ? pair : pair.substring(0, equals);
            if (URLDecoder.decode(key, StandardCharsets.UTF_8).equals(name)) {
                return equals < 0 ? "" : URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static final class DashboardCache {
        private final Path project;
        private AnalysisResult result;
        private long timestamp;

        DashboardCache(Path project) {
            this.project = project;
        }

        synchronized AnalysisResult get() throws IOException {
            long now = System.currentTimeMillis();
            if (result == null || (now - timestamp) > CACHE_TTL_MS) {
                result = new ProjectAnalyzer().analyze(project);
                timestamp = System.currentTimeMillis();
            }
            return result;
        }
    }

    private static final class DashboardCaches {
        private static final int MAX_PROJECTS = 8;
        private final Map<Path, DashboardCache> byProject = new ConcurrentHashMap<>();

        DashboardCache forProject(Path project) {
            if (byProject.size() >= MAX_PROJECTS && !byProject.containsKey(project)) {
                byProject.clear();
            }
            return byProject.computeIfAbsent(project, DashboardCache::new);
        }
    }

    private static void handleReport(HttpExchange exchange, DashboardCache dashboardCache) throws IOException {
        Path temporaryReport = null;
        try {
            AnalysisResult result = dashboardCache.get();
            temporaryReport = Files.createTempFile("cleancheck-web-report-", ".html");
            String path = new HtmlReportGenerator().generateStandalone(result, temporaryReport);
            String html = Files.readString(Path.of(path));
            respond(exchange, HTTP_OK, HTML_UTF8, html);
        } catch (IOException | RuntimeException ex) {
            System.err.println("CleanCheck Web report failed: " + safeErrorDetail(ex));
            respond(exchange, HTTP_INTERNAL_ERROR, TEXT_UTF8, "Report failed. See server log for details.");
        } finally {
            if (temporaryReport != null) {
                Files.deleteIfExists(temporaryReport);
            }
        }
    }
}
