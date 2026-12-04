package com.cleancheck.application;

import com.cleancheck.analysis.Warning;
import com.cleancheck.database.DatabaseInitializer;
import com.cleancheck.database.DatabaseConnection;
import com.cleancheck.database.repository.IssueRepository;
import com.cleancheck.database.service.IssueData;
import com.cleancheck.database.service.IssueComparisonService;
import com.cleancheck.database.repository.ProjectRepository;
import com.cleancheck.database.repository.ScanRepository;
import com.cleancheck.database.service.ScanPersistenceService;
import com.cleancheck.quality.QualityScore;
import com.cleancheck.report.HtmlReportGenerator;
import com.cleancheck.report.JsonReportExporter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Minimal local web UI bound to 127.0.0.1 only (not reachable from other
 * machines). Open http://localhost:8080/ Serves JSON analysis and a simple HTML
 * dashboard without changing the desktop app. The project given at start-up
 * is the default; any other project folder can be analyzed by adding
 * {@code ?project=<folder>} or by typing the folder on the home page.
 */
public final class WebServer {

    private WebServer() {
    }

    public static void main(String[] args) throws Exception {
        int port = 8080;
        if (args.length == 0) {
            System.err.println("Usage: WebServer <project-folder> [port]");
            return;
        }
        Path defaultProject = Path.of(args[0]).toAbsolutePath().normalize();
        if (args.length > 1) {
            port = Integer.parseInt(args[1]);
        }

        RunningServer running = start(defaultProject, port);
        Runtime.getRuntime().addShutdownHook(new Thread(running::close, "cleancheck-web-shutdown"));
        int actualPort = running.server().getAddress().getPort();
        System.out.println("CleanCheck Web UI: http://127.0.0.1:" + actualPort + "/");
        System.out.println("Project: " + defaultProject);
        System.out.println("API:     http://127.0.0.1:" + actualPort + "/api/v1/scan");
        System.out.println("New scan: POST http://127.0.0.1:" + actualPort + "/api/v1/scans");
        System.out.println("Health:  http://127.0.0.1:" + actualPort + "/api/v1/health");
        System.out.println("Report:  http://127.0.0.1:" + actualPort + "/dashboard");
    }

    static RunningServer start(Path project, int port) throws IOException {
        Path normalizedProject = project.toAbsolutePath().normalize();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        AtomicInteger workerNumber = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                4, 4, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(32),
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

    private static void route(HttpExchange exchange, Path project, DashboardCaches dashboardCaches, ApiAuthManager authManager) throws IOException {
        String host = exchange.getRequestHeaders().getFirst("Host");
        if (!isLocalHost(host)) {
            respond(exchange, 403, "text/plain; charset=utf-8", "Only local Host values are accepted.");
            return;
        }
        String requestPath = exchange.getRequestURI().getPath();
        String requestMethod = exchange.getRequestMethod();
        if ("/api/v1/health".equals(requestPath)) {
            if (!"GET".equals(requestMethod)) {
                exchange.getResponseHeaders().set("Allow", "GET");
                respond(exchange, 405, "application/json; charset=utf-8", "{\"error\":\"Method not allowed.\"}");
            } else {
                respond(exchange, 200, "application/json; charset=utf-8", "{\"status\":\"UP\"}");
            }
            return;
        }
        if ("/api/v1/auth/login".equals(requestPath)) {
            if (!"POST".equals(requestMethod)) {
                exchange.getResponseHeaders().set("Allow", "POST");
                respond(exchange, 405, "application/json; charset=utf-8", "{\"error\":\"Method not allowed.\"}");
            } else {
                handleLogin(exchange, authManager);
            }
            return;
        }
        if (requestPath.startsWith("/api/v1/")) {
            if (!authManager.isConfigured()) {
                respond(exchange, 503, "application/json; charset=utf-8",
                        "{\"error\":\"API authentication is not configured. Set CLEANCHECK_API_USERNAME and CLEANCHECK_API_PASSWORD.\"}");
                return;
            }
            ApiAuthManager.Principal principal = authManager.authenticate(exchange.getRequestHeaders().getFirst("Authorization"));
            if (principal == null) {
                exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer realm=\"CleanCheck API\"");
                respond(exchange, 401, "application/json; charset=utf-8", "{\"error\":\"Missing, invalid, or expired bearer token.\"}");
                return;
            }
            if ("/api/v1/auth/me".equals(requestPath)) {
                if (!"GET".equals(requestMethod)) {
                    exchange.getResponseHeaders().set("Allow", "GET");
                    respond(exchange, 405, "application/json; charset=utf-8", "{\"error\":\"Method not allowed.\"}");
                } else {
                    respond(exchange, 200, "application/json; charset=utf-8",
                            "{\"username\":" + quote(principal.username()) + ",\"expiresAt\":" + principal.expiresAtEpochSecond() + "}");
                }
                return;
            }
            if ("/api/v1/auth/logout".equals(requestPath)) {
                if (!"POST".equals(requestMethod)) {
                    exchange.getResponseHeaders().set("Allow", "POST");
                    respond(exchange, 405, "application/json; charset=utf-8", "{\"error\":\"Method not allowed.\"}");
                } else {
                    authManager.revoke(exchange.getRequestHeaders().getFirst("Authorization"));
                    exchange.sendResponseHeaders(204, -1);
                    exchange.close();
                }
                return;
            }
        }
        if ("/api/v1/scans".equals(requestPath)) {
            if (!"POST".equals(requestMethod)) {
                exchange.getResponseHeaders().set("Allow", "POST");
                respond(exchange, 405, "text/plain; charset=utf-8", "Method not allowed.");
                return;
            }
            Path selected = requireProject(exchange, project);
            if (selected != null) {
                handleCreateScan(exchange, selected);
            }
            return;
        }
        if (requestPath.startsWith("/api/v1/projects/") && requestPath.endsWith("/baseline")) {
            String projectId = requestPath.substring("/api/v1/projects/".length(), requestPath.length() - "/baseline".length());
            if ("GET".equals(requestMethod)) {
                handleGetProjectBaseline(exchange, projectId);
            } else if ("PUT".equals(requestMethod)) {
                handleSetProjectBaseline(exchange, projectId);
            } else if ("PATCH".equals(requestMethod)) {
                handlePatchProjectBaseline(exchange, projectId);
            } else if ("DELETE".equals(requestMethod)) {
                handleDeleteProjectBaseline(exchange, projectId);
            } else {
                exchange.getResponseHeaders().set("Allow", "GET, PUT, PATCH, DELETE");
                respond(exchange, 405, "application/json; charset=utf-8", "{\"error\":\"Method not allowed.\"}");
            }
            return;
        }
        if (!"GET".equals(requestMethod)) {
            exchange.getResponseHeaders().set("Allow", "GET");
            respond(exchange, 405, "text/plain; charset=utf-8", "Method not allowed.");
            return;
        }
        if (requestPath.startsWith("/api/v1/scans/compare/")) {
            handleCompareScans(exchange, requestPath.substring("/api/v1/scans/compare/".length()));
            return;
        }
        if (requestPath.startsWith("/api/v1/scans/")) {
            handleGetScan(exchange, requestPath.substring("/api/v1/scans/".length()));
            return;
        }
        if (requestPath.startsWith("/api/v1/projects/") && requestPath.endsWith("/scans")) {
            String projectId = requestPath.substring("/api/v1/projects/".length(), requestPath.length() - "/scans".length());
            handleProjectScanHistory(exchange, projectId);
            return;
        }
        switch (requestPath) {
            case "/" ->
                handleHome(exchange, project);
            case "/api/v1/scan" -> {
                Path selected = requireProject(exchange, project);
                if (selected != null) {
                    handleAnalyze(exchange, selected);
                }
            }
            case "/dashboard" -> {
                Path selected = requireProject(exchange, project);
                if (selected != null) {
                    handleReport(exchange, dashboardCaches.forProject(selected));
                }
            }
            case "/api/v1/health" ->
                respond(exchange, 200, "application/json; charset=utf-8", "{\"status\":\"UP\"}");
            default ->
                respond(exchange, 404, "text/plain; charset=utf-8", "Not found.");
        }
    }

    private static void handleLogin(HttpExchange exchange, ApiAuthManager authManager) throws IOException {
        if (!authManager.isConfigured()) {
            respond(exchange, 503, "application/json; charset=utf-8",
                    "{\"error\":\"API authentication is not configured. Set CLEANCHECK_API_USERNAME and CLEANCHECK_API_PASSWORD.\"}");
            return;
        }
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.toLowerCase(java.util.Locale.ROOT).startsWith("application/json")) {
            respond(exchange, 415, "application/json; charset=utf-8", "{\"error\":\"Content-Type must be application/json.\"}");
            return;
        }
        byte[] body = exchange.getRequestBody().readNBytes(4097);
        if (body.length > 4096) {
            respond(exchange, 413, "application/json; charset=utf-8", "{\"error\":\"Request body is too large.\"}");
            return;
        }
        String json = new String(body, StandardCharsets.UTF_8);
        String username = jsonStringField(json, "username");
        String password = jsonStringField(json, "password");
        if (username == null || password == null) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"JSON body must include username and password strings.\"}");
            return;
        }
        ApiAuthManager.IssuedToken token = authManager.login(username, password);
        if (token == null) {
            respond(exchange, 401, "application/json; charset=utf-8", "{\"error\":\"Invalid username or password.\"}");
            return;
        }
        respond(exchange, 200, "application/json; charset=utf-8",
                "{\"accessToken\":\"" + token.value() + "\",\"tokenType\":\"Bearer\",\"expiresIn\":" + token.expiresInSeconds() + "}");
    }

    private static String jsonStringField(String json, String field) {
        Matcher matcher = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").matcher(json);
        if (!matcher.find()) return null;
        String raw = matcher.group(1);
        StringBuilder decoded = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c != '\\') { decoded.append(c); continue; }
            if (++i >= raw.length()) return null;
            char escaped = raw.charAt(i);
            switch (escaped) {
                case '\\', '"', '/' -> decoded.append(escaped);
                case 'b' -> decoded.append('\b');
                case 'f' -> decoded.append('\f');
                case 'n' -> decoded.append('\n');
                case 'r' -> decoded.append('\r');
                case 't' -> decoded.append('\t');
                case 'u' -> {
                    if (i + 4 >= raw.length()) return null;
                    try { decoded.append((char) Integer.parseInt(raw.substring(i + 1, i + 5), 16)); }
                    catch (NumberFormatException malformed) { return null; }
                    i += 4;
                }
                default -> { return null; }
            }
        }
        return decoded.toString();
    }

    private static void handleHome(HttpExchange exchange, Path defaultProject) throws IOException {
        ProjectChoice choice = chooseProject(exchange, defaultProject);
        Path project = choice.path();
        String query = choice.rawInput().isEmpty()
                ? ""
                : "?project=" + URLEncoder.encode(project.toString(), StandardCharsets.UTF_8);
        String notice = choice.invalid()
                ? "<p class=\"error\">That folder was not found. Type the full path of an existing project folder.</p>"
                : "";
        String html = """
                <!DOCTYPE html>
                <html lang="en"><head>
                <meta charset="utf-8"/>
                <title>CleanCheck Web</title>
                <style>
                body{font-family:Segoe UI,system-ui,sans-serif;margin:0;background:#F4F7FE;color:#0F172A}
                header{background:#0F172A;color:#fff;padding:20px 28px}
                main{max-width:960px;margin:24px auto;padding:0 16px}
                .card{background:#fff;border-radius:16px;padding:20px;margin-bottom:16px;
                box-shadow:0 8px 24px rgba(15,23,42,.08)}
                a.btn,button{display:inline-block;background:#2563EB;color:#fff;text-decoration:none;border:0;
                padding:12px 18px;border-radius:12px;font-weight:600;margin-right:8px;font-size:16px;cursor:pointer}
                form{display:flex;gap:8px;flex-wrap:wrap}
                input[type=text]{flex:1;min-width:260px;padding:12px;border:1px solid #CBD5E1;
                border-radius:12px;font-size:15px}
                .error{color:#B91C1C;font-weight:600}
                code{background:#E2E8F0;padding:2px 6px;border-radius:6px}
                </style></head><body>
                <header><h1>CleanCheck Web UI</h1>
                <p>Local read-only view of the same analyzer used by the desktop app.</p></header>
                <main>
                <div class="card">
                <h2>Project</h2>
                <p><code>{{PROJECT}}</code></p>
                <p>
                <a class="btn" href="/api/v1/scan{{QUERY}}">JSON analysis</a>
                <a class="btn" href="/dashboard{{QUERY}}">HTML report</a>
                </p>
                </div>
                <div class="card">
                <h2>Analyze another project</h2>
                {{NOTICE}}
                <form method="get" action="/">
                <input type="text" name="project" value="{{INPUT}}" placeholder="D:\\Projects\\MyApp" aria-label="Project folder"/>
                <button type="submit">Select project</button>
                </form>
                <p>Enter the full path of any Java project folder, then use the buttons above for its analysis or report.</p>
                </div>
                <div class="card">
                <h2>How to run</h2>
                <p>Double-click <code>start-server.bat</code>, or run:</p>
                <p><code>mvnw.cmd compile exec:java -Dexec.mainClass=com.cleancheck.application.WebServer "-Dexec.args=. 8080"</code></p>
                <p>The first argument is the default project folder and the second is the port.</p>
                </div>
                </main></body></html>
                """
                .replace("{{PROJECT}}", escapeHtml(project.toString()))
                .replace("{{QUERY}}", query)
                .replace("{{NOTICE}}", notice)
                .replace("{{INPUT}}", escapeHtml(choice.rawInput()));
        respond(exchange, choice.invalid() ? 400 : 200, "text/html; charset=utf-8", html);
    }

    /** The project a request wants analyzed, read from the optional {@code project} query parameter. */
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

    /** Returns the project to analyze, or answers 400 and returns null when the requested folder is invalid. */
    private static Path requireProject(HttpExchange exchange, Path defaultProject) throws IOException {
        ProjectChoice choice = chooseProject(exchange, defaultProject);
        if (choice.invalid()) {
            respond(exchange, 400, "application/json; charset=utf-8",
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

    private static void handleAnalyze(HttpExchange exchange, Path project) throws IOException {
        try {
            AnalysisResult result = new ProjectAnalyzer().analyze(project);
            String json = JsonReportExporter.toJson(result);
            respond(exchange, 200, "application/json; charset=utf-8", json);
        } catch (Exception ex) {
            // Do not leak internal exception details to the HTTP client.
            System.err.println("CleanCheck Web analyze failed: " + safeErrorDetail(ex));
            respond(exchange, 500, "application/json; charset=utf-8",
                    "{\"error\":" + quote("Analysis failed. See server log for details.") + "}");
        }
    }

    private static void handleCreateScan(HttpExchange exchange, Path project) throws IOException {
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
            respond(exchange, 201, "application/json; charset=utf-8", json);
        } catch (Exception ex) {
            System.err.println("CleanCheck Web scan persistence failed: " + safeErrorDetail(ex));
            respond(exchange, 500, "application/json; charset=utf-8",
                    "{\"error\":" + quote("Scan could not be analyzed or saved.") + "}");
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

    private static void handleGetScan(HttpExchange exchange, String scanIdText) throws IOException {
        final int scanId;
        try {
            if (scanIdText.isBlank() || !scanIdText.chars().allMatch(Character::isDigit)) {
                throw new NumberFormatException("Scan ID must contain digits only.");
            }
            scanId = Integer.parseInt(scanIdText);
            if (scanId < 1) {
                throw new NumberFormatException("Scan ID must be positive.");
            }
        } catch (NumberFormatException invalidId) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"Scan ID must be a positive integer.\"}");
            return;
        }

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
                    respond(exchange, 404, "application/json; charset=utf-8", "{\"error\":\"Scan not found.\"}");
                    return;
                }
                StringBuilder json = new StringBuilder("{\n")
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
                List<IssueData> issues = new IssueRepository().findByScan(scanId);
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
                respond(exchange, 200, "application/json; charset=utf-8", json.toString());
            }
        } catch (Exception ex) {
            System.err.println("CleanCheck Web scan lookup failed: " + safeErrorDetail(ex));
            respond(exchange, 500, "application/json; charset=utf-8", "{\"error\":\"Scan could not be loaded.\"}");
        }
    }

    private static void handleProjectScanHistory(HttpExchange exchange, String projectIdText) throws IOException {
        final int projectId;
        try {
            if (projectIdText.isBlank() || !projectIdText.chars().allMatch(Character::isDigit)) {
                throw new NumberFormatException("Project ID must contain digits only.");
            }
            projectId = Integer.parseInt(projectIdText);
            if (projectId < 1) {
                throw new NumberFormatException("Project ID must be positive.");
            }
        } catch (NumberFormatException invalidId) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"Project ID must be a positive integer.\"}");
            return;
        }

        String projectSql = "SELECT ProjectName FROM Project WHERE ProjectId = ?";
        String scansSql = """
                SELECT ScanId, ScanDate, QualityScore, TotalIssues, CriticalCount, WarningCount, InfoCount
                FROM Scan WHERE ProjectId = ? ORDER BY ScanId DESC
                """;
        try (Connection connection = DatabaseConnection.getConnection()) {
            String projectName;
            try (PreparedStatement projectStatement = connection.prepareStatement(projectSql)) {
                projectStatement.setInt(1, projectId);
                try (ResultSet projectRow = projectStatement.executeQuery()) {
                    if (!projectRow.next()) {
                        respond(exchange, 404, "application/json; charset=utf-8", "{\"error\":\"Project not found.\"}");
                        return;
                    }
                    projectName = projectRow.getString("ProjectName");
                }
            }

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
            respond(exchange, 200, "application/json; charset=utf-8", json.toString());
        } catch (Exception ex) {
            System.err.println("CleanCheck Web scan history lookup failed: " + safeErrorDetail(ex));
            respond(exchange, 500, "application/json; charset=utf-8", "{\"error\":\"Scan history could not be loaded.\"}");
        }
    }

    private static void handleGetProjectBaseline(HttpExchange exchange, String projectIdText) throws IOException {
        final int projectId;
        try {
            projectId = parsePositiveId(projectIdText);
        } catch (NumberFormatException invalidId) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"Project ID must be a positive integer.\"}");
            return;
        }
        String projectSql = "SELECT ProjectName FROM Project WHERE ProjectId = ?";
        String baselineSql = """
                SELECT b.ScanId, s.ScanDate, s.QualityScore, s.TotalIssues
                FROM Baseline b JOIN Scan s ON s.ScanId = b.ScanId
                WHERE b.ProjectId = ?
                """;
        try (Connection connection = DatabaseConnection.getConnection()) {
            String projectName;
            try (PreparedStatement statement = connection.prepareStatement(projectSql)) {
                statement.setInt(1, projectId);
                try (ResultSet row = statement.executeQuery()) {
                    if (!row.next()) {
                        respond(exchange, 404, "application/json; charset=utf-8", "{\"error\":\"Project not found.\"}");
                        return;
                    }
                    projectName = row.getString("ProjectName");
                }
            }
            String json;
            try (PreparedStatement statement = connection.prepareStatement(baselineSql)) {
                statement.setInt(1, projectId);
                try (ResultSet row = statement.executeQuery()) {
                    if (row.next()) {
                        json = """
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
                    } else {
                        json = """
                                {
                                  "projectId": %d,
                                  "projectName": %s,
                                  "baseline": null
                                }
                                """.formatted(projectId, quote(projectName));
                    }
                }
            }
            respond(exchange, 200, "application/json; charset=utf-8", json);
        } catch (Exception ex) {
            System.err.println("CleanCheck Web baseline lookup failed: " + safeErrorDetail(ex));
            respond(exchange, 500, "application/json; charset=utf-8", "{\"error\":\"Project baseline could not be loaded.\"}");
        }
    }

    private static void handleSetProjectBaseline(HttpExchange exchange, String projectIdText) throws IOException {
        final int projectId;
        try {
            projectId = parsePositiveId(projectIdText);
        } catch (NumberFormatException invalidId) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"Project ID must be a positive integer.\"}");
            return;
        }
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.toLowerCase(java.util.Locale.ROOT).startsWith("application/json")) {
            respond(exchange, 415, "application/json; charset=utf-8", "{\"error\":\"Content-Type must be application/json.\"}");
            return;
        }

        byte[] body = exchange.getRequestBody().readNBytes(4097);
        if (body.length > 4096) {
            respond(exchange, 413, "application/json; charset=utf-8", "{\"error\":\"Request body is too large.\"}");
            return;
        }
        Matcher matcher = Pattern.compile("\\\"scanId\\\"\\s*:\\s*(\\d+)").matcher(new String(body, StandardCharsets.UTF_8));
        if (!matcher.find()) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"JSON body must include a positive scanId.\"}");
            return;
        }
        String scanIdText = matcher.group(1);
        if (matcher.find()) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"JSON body must include scanId only once.\"}");
            return;
        }
        final int scanId;
        try {
            scanId = parsePositiveId(scanIdText);
        } catch (NumberFormatException invalidId) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"scanId must be a positive integer.\"}");
            return;
        }
        if (!new ScanRepository().setBaseline(projectId, scanId)) {
            respond(exchange, 404, "application/json; charset=utf-8", "{\"error\":\"Project or scan not found for this project.\"}");
            return;
        }
        respond(exchange, 200, "application/json; charset=utf-8",
                "{\"projectId\":" + projectId + ",\"baselineScanId\":" + scanId + ",\"updated\":true}");
    }

    private static void handlePatchProjectBaseline(HttpExchange exchange, String projectIdText) throws IOException {
        final int projectId;
        try { projectId = parsePositiveId(projectIdText); }
        catch (NumberFormatException invalidId) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"Project ID must be a positive integer.\"}");
            return;
        }
        int scanId = readScanIdBody(exchange);
        if (scanId < 0) return;
        if (!new ScanRepository().updateBaseline(projectId, scanId)) {
            respond(exchange, 404, "application/json; charset=utf-8", "{\"error\":\"Baseline not found, or scan does not belong to this project. Use PUT to create a baseline.\"}");
            return;
        }
        respond(exchange, 200, "application/json; charset=utf-8",
                "{\"projectId\":" + projectId + ",\"baselineScanId\":" + scanId + ",\"updated\":true}");
    }

    private static int readScanIdBody(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.toLowerCase(java.util.Locale.ROOT).startsWith("application/json")) {
            respond(exchange, 415, "application/json; charset=utf-8", "{\"error\":\"Content-Type must be application/json.\"}");
            return -1;
        }
        byte[] body = exchange.getRequestBody().readNBytes(4097);
        if (body.length > 4096) {
            respond(exchange, 413, "application/json; charset=utf-8", "{\"error\":\"Request body is too large.\"}");
            return -1;
        }
        Matcher matcher = Pattern.compile("\"scanId\"\\s*:\\s*(\\d+)").matcher(new String(body, StandardCharsets.UTF_8));
        if (!matcher.find()) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"JSON body must include a positive scanId.\"}");
            return -1;
        }
        String id = matcher.group(1);
        if (matcher.find()) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"JSON body must include scanId only once.\"}");
            return -1;
        }
        try { return parsePositiveId(id); }
        catch (NumberFormatException invalidId) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"scanId must be a positive integer.\"}");
            return -1;
        }
    }

    private static void handleDeleteProjectBaseline(HttpExchange exchange, String projectIdText) throws IOException {
        final int projectId;
        try { projectId = parsePositiveId(projectIdText); }
        catch (NumberFormatException invalidId) {
            respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"Project ID must be a positive integer.\"}");
            return;
        }
        if (!new ScanRepository().deleteBaseline(projectId)) {
            respond(exchange, 404, "application/json; charset=utf-8", "{\"error\":\"Baseline not found.\"}");
            return;
        }
        exchange.sendResponseHeaders(204, -1);
        exchange.close();
    }

    private record StoredScan(int scanId, int projectId, int score, int totalIssues,
                              int critical, int warning, int info) {
    }

    private static void handleCompareScans(HttpExchange exchange, String idsText) throws IOException {
        String[] ids = idsText.split("/", -1);
        if (ids.length != 2) {
            respond(exchange, 400, "application/json; charset=utf-8",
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
            respond(exchange, 400, "application/json; charset=utf-8",
                    "{\"error\":\"Provide two different positive scan IDs.\"}");
            return;
        }

        String sql = """
                SELECT ScanId, ProjectId, QualityScore, TotalIssues, CriticalCount, WarningCount, InfoCount
                FROM Scan WHERE ScanId IN (?, ?)
                """;
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, previousId);
            statement.setInt(2, currentId);
            StoredScan previous = null;
            StoredScan current = null;
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    StoredScan scan = new StoredScan(rows.getInt("ScanId"), rows.getInt("ProjectId"),
                            rows.getInt("QualityScore"), rows.getInt("TotalIssues"),
                            rows.getInt("CriticalCount"), rows.getInt("WarningCount"), rows.getInt("InfoCount"));
                    if (scan.scanId() == previousId) previous = scan;
                    if (scan.scanId() == currentId) current = scan;
                }
            }
            if (previous == null || current == null) {
                respond(exchange, 404, "application/json; charset=utf-8", "{\"error\":\"One or both scans were not found.\"}");
                return;
            }
            if (previous.projectId() != current.projectId()) {
                respond(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"Scans must belong to the same project.\"}");
                return;
            }

            IssueComparisonService.ComparisonResult changes =
                    new IssueComparisonService().compareScans(previousId, currentId);
            String json = """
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
                    """.formatted(previous.projectId(), previousId, currentId,
                    current.score() - previous.score(), current.totalIssues() - previous.totalIssues(),
                    current.critical() - previous.critical(), current.warning() - previous.warning(),
                    current.info() - previous.info(), changes.getNewIssues(), changes.getResolvedIssues(),
                    changes.getUnchangedIssues(), changes.getMovedIssues(), changes.getChangedIssues(),
                    changes.getNewCriticalIssues());
            respond(exchange, 200, "application/json; charset=utf-8", json);
        } catch (Exception ex) {
            System.err.println("CleanCheck Web scan comparison failed: " + safeErrorDetail(ex));
            respond(exchange, 500, "application/json; charset=utf-8", "{\"error\":\"Scans could not be compared.\"}");
        }
    }

    private static int parsePositiveId(String text) {
        if (text == null || text.isBlank() || !text.chars().allMatch(Character::isDigit)) {
            throw new NumberFormatException("ID must contain digits only.");
        }
        int id = Integer.parseInt(text);
        if (id < 1) throw new NumberFormatException("ID must be positive.");
        return id;
    }

    // --- dashboard cache: avoids re-scanning on every page refresh ---
    /** Maximum age of a cached dashboard result in milliseconds (5 minutes). */
    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;

    /** Each server owns its cache so embedded servers cannot leak results between projects. */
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

    /** Keeps one dashboard cache per analyzed project, bounded so memory use stays small. */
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
            respond(exchange, 200, "text/html; charset=utf-8", html);
        } catch (Exception ex) {
            System.err.println("CleanCheck Web report failed: " + safeErrorDetail(ex));
            respond(exchange, 500, "text/plain; charset=utf-8", "Report failed. See server log for details.");
        } finally {
            if (temporaryReport != null) {
                Files.deleteIfExists(temporaryReport);
            }
        }
    }

    private static void respond(HttpExchange exchange, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String quote(String s) {
        return JsonReportExporter.quote(s);
    }

    static String escapeHtml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /**
     * Safe one-line detail for local server logs only (never returned to
     * clients).
     */
    private static String safeErrorDetail(Throwable ex) {
        if (ex == null) {
            return "unknown error";
        }
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        // Keep log lines bounded; paths/messages can be long.
        String trimmed = message.replace('\r', ' ').replace('\n', ' ').trim();
        return ex.getClass().getSimpleName() + ": "
                + (trimmed.length() > 400 ? trimmed.substring(0, 400) + "…" : trimmed);
    }

    /**
     * Accepts only loopback Host values: localhost, 127.0.0.1, ::1, and
     * bracketed [::1], optionally with a numeric TCP port in 1–65535.
     */
    private static boolean isLocalHost(String host) {
        if (host == null) {
            return false;
        }
        String value = host.trim().toLowerCase(java.util.Locale.ROOT);
        String hostname;
        String portText = null;

        if (value.startsWith("[")) {
            int close = value.indexOf(']');
            if (close <= 1) {
                return false;
            }
            hostname = value.substring(1, close);
            if (close + 1 < value.length()) {
                if (value.charAt(close + 1) != ':' || close + 2 >= value.length()) {
                    return false;
                }
                portText = value.substring(close + 2);
            }
        } else if (value.equals("localhost") || value.equals("127.0.0.1") || value.equals("::1")) {
            hostname = value;
        } else {
            // IPv4 or hostname with optional :port — last colon separates port for non-IPv6 forms.
            int separator = value.lastIndexOf(':');
            if (separator <= 0 || separator == value.length() - 1) {
                return false;
            }
            hostname = value.substring(0, separator);
            portText = value.substring(separator + 1);
        }

        if (portText != null) {
            if (!portText.chars().allMatch(Character::isDigit) || portText.length() > 5) {
                return false;
            }
            try {
                int port = Integer.parseInt(portText);
                if (port < 1 || port > 65535) {
                    return false;
                }
            } catch (NumberFormatException invalidPort) {
                return false;
            }
        }

        return hostname.equals("localhost")
                || hostname.equals("127.0.0.1")
                || hostname.equals("::1");
    }
}
