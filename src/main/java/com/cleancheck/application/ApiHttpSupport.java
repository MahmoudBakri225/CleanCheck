package com.cleancheck.application;

import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Shared HTTP response helpers, status constants, request validation, and Host checks. */
final class ApiHttpSupport {

    static final int HTTP_OK = 200;
    static final int HTTP_CREATED = 201;
    static final int HTTP_NO_CONTENT = 204;
    static final int HTTP_BAD_REQUEST = 400;
    static final int HTTP_UNAUTHORIZED = 401;
    static final int HTTP_FORBIDDEN = 403;
    static final int HTTP_NOT_FOUND = 404;
    static final int HTTP_METHOD_NOT_ALLOWED = 405;
    static final int HTTP_PAYLOAD_TOO_LARGE = 413;
    static final int HTTP_UNSUPPORTED_MEDIA_TYPE = 415;
    static final int HTTP_INTERNAL_ERROR = 500;
    static final int HTTP_SERVICE_UNAVAILABLE = 503;

    static final int MAX_JSON_BODY_BYTES = 4096;
    static final int MAX_TCP_PORT = 65535;
    static final String JSON_UTF8 = "application/json; charset=utf-8";
    static final String TEXT_UTF8 = "text/plain; charset=utf-8";
    static final String HTML_UTF8 = "text/html; charset=utf-8";
    private static final int MAX_LOG_DETAIL_CHARS = 400;
    private static final int MAX_PORT_DIGITS = 5;

    private ApiHttpSupport() {
    }

    static void setSecurityHeaders(HttpExchange exchange) {
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
    }

    static void respondNoContent(HttpExchange exchange) throws IOException {
        setSecurityHeaders(exchange);
        exchange.sendResponseHeaders(HTTP_NO_CONTENT, -1);
        exchange.close();
    }

    static void respondMethodNotAllowed(HttpExchange exchange, String allow, boolean json) throws IOException {
        exchange.getResponseHeaders().set("Allow", allow);
        if (json) {
            respond(exchange, HTTP_METHOD_NOT_ALLOWED, JSON_UTF8, "{\"error\":\"Method not allowed.\"}");
        } else {
            respond(exchange, HTTP_METHOD_NOT_ALLOWED, TEXT_UTF8, "Method not allowed.");
        }
    }

    static void respond(HttpExchange exchange, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type);
        setSecurityHeaders(exchange);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    static String readJsonBody(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("application/json")) {
            respond(exchange, HTTP_UNSUPPORTED_MEDIA_TYPE, JSON_UTF8,
                    "{\"error\":\"Content-Type must be application/json.\"}");
            return null;
        }
        byte[] body = exchange.getRequestBody().readNBytes(MAX_JSON_BODY_BYTES + 1);
        if (body.length > MAX_JSON_BODY_BYTES) {
            respond(exchange, HTTP_PAYLOAD_TOO_LARGE, JSON_UTF8, "{\"error\":\"Request body is too large.\"}");
            return null;
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    static int readScanIdBody(HttpExchange exchange) throws IOException {
        String raw = readJsonBody(exchange);
        if (raw == null) {
            return -1;
        }
        String id = ApiJsonCodec.jsonPositiveIntField(raw, "scanId");
        if (id == null) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8,
                    "{\"error\":\"JSON body must include a single positive scanId.\"}");
            return -1;
        }
        try {
            return parsePositiveId(id);
        } catch (NumberFormatException invalidId) {
            respond(exchange, HTTP_BAD_REQUEST, JSON_UTF8, "{\"error\":\"scanId must be a positive integer.\"}");
            return -1;
        }
    }

    static int parsePositiveId(String text) {
        if (text == null || text.isBlank() || !text.chars().allMatch(Character::isDigit)) {
            throw new NumberFormatException("ID must contain digits only.");
        }
        int id = Integer.parseInt(text);
        if (id < 1) {
            throw new NumberFormatException("ID must be positive.");
        }
        return id;
    }

    static String safeErrorDetail(Throwable ex) {
        if (ex == null) {
            return "unknown error";
        }
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        String trimmed = message.replace('\r', ' ').replace('\n', ' ').trim();
        return ex.getClass().getSimpleName() + ": "
                + (trimmed.length() > MAX_LOG_DETAIL_CHARS ? trimmed.substring(0, MAX_LOG_DETAIL_CHARS) + "…" : trimmed);
    }

    /** Accepts only loopback Host values: localhost, 127.0.0.1, ::1, and [::1], optionally with TCP port 1..65535. */
    static boolean isLocalHost(String host) {
        if (host == null) {
            return false;
        }
        String value = host.trim().toLowerCase(Locale.ROOT);
        String[] hostAndPort = splitHostAndPort(value);
        if (hostAndPort == null) {
            return false;
        }
        if (hostAndPort[1] != null && !isValidPortText(hostAndPort[1])) {
            return false;
        }
        String hostname = hostAndPort[0];
        return "localhost".equals(hostname) || "127.0.0.1".equals(hostname) || "::1".equals(hostname);
    }

    private static String[] splitHostAndPort(String value) {
        if (value.startsWith("[")) {
            int close = value.indexOf(']');
            if (close <= 1) {
                return null;
            }
            String hostname = value.substring(1, close);
            if (close + 1 == value.length()) {
                return new String[]{hostname, null};
            }
            if (value.charAt(close + 1) != ':' || close + 2 >= value.length()) {
                return null;
            }
            return new String[]{hostname, value.substring(close + 2)};
        }
        if ("localhost".equals(value) || "127.0.0.1".equals(value) || "::1".equals(value)) {
            return new String[]{value, null};
        }
        int separator = value.lastIndexOf(':');
        if (separator <= 0 || separator == value.length() - 1) {
            return null;
        }
        return new String[]{value.substring(0, separator), value.substring(separator + 1)};
    }

    private static boolean isValidPortText(String portText) {
        if (!portText.chars().allMatch(Character::isDigit) || portText.length() > MAX_PORT_DIGITS) {
            return false;
        }
        try {
            int port = Integer.parseInt(portText);
            return port >= 1 && port <= MAX_TCP_PORT;
        } catch (NumberFormatException invalidPort) {
            return false;
        }
    }
}
