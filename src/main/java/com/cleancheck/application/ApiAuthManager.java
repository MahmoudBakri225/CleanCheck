package com.cleancheck.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Issues short-lived, opaque bearer tokens for the local CleanCheck API. */
final class ApiAuthManager {

    static final long TOKEN_TTL_SECONDS = 900;
    private static final int TOKEN_BYTES = 32;

    private final String username;
    private final byte[] usernameDigest;
    private final byte[] passwordDigest;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final boolean configured;

    record Principal(String username, long expiresAtEpochSecond) { }
    record IssuedToken(String value, long expiresInSeconds) { }
    private record Session(String username, long expiresAtEpochSecond) { }

    ApiAuthManager() {
        username = configuredValue("CLEANCHECK_API_USERNAME", "cleancheck.api.username");
        String password = configuredValue("CLEANCHECK_API_PASSWORD", "cleancheck.api.password");
        configured = username != null && !username.isBlank()
                && password != null && password.length() >= 12;
        usernameDigest = configured ? digest(username) : new byte[32];
        passwordDigest = configured ? digest(password) : new byte[32];
    }

    boolean isConfigured() {
        return configured;
    }

    IssuedToken login(String suppliedUsername, String suppliedPassword) {
        if (!configured || suppliedUsername == null || suppliedPassword == null) {
            return null;
        }
        boolean usernameMatches = MessageDigest.isEqual(usernameDigest, digest(suppliedUsername));
        boolean passwordMatches = MessageDigest.isEqual(passwordDigest, digest(suppliedPassword));
        if (!usernameMatches || !passwordMatches) {
            return null;
        }

        byte[] randomToken = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(randomToken);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomToken);
        long expiresAt = Instant.now().getEpochSecond() + TOKEN_TTL_SECONDS;
        purgeExpired();
        sessions.put(tokenDigest(token), new Session(username, expiresAt));
        return new IssuedToken(token, TOKEN_TTL_SECONDS);
    }

    Principal authenticate(String authorizationHeader) {
        if (!configured || authorizationHeader == null
                || !authorizationHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        String token = authorizationHeader.substring(7).trim();
        if (token.isEmpty() || token.chars().anyMatch(Character::isWhitespace)) {
            return null;
        }
        String key = tokenDigest(token);
        Session session = sessions.get(key);
        if (session == null) {
            return null;
        }
        if (session.expiresAtEpochSecond() <= Instant.now().getEpochSecond()) {
            sessions.remove(key, session);
            return null;
        }
        return new Principal(session.username(), session.expiresAtEpochSecond());
    }

    boolean revoke(String authorizationHeader) {
        if (authorizationHeader == null
                || !authorizationHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return false;
        }
        String token = authorizationHeader.substring(7).trim();
        return !token.isEmpty() && sessions.remove(tokenDigest(token)) != null;
    }

    private void purgeExpired() {
        long now = Instant.now().getEpochSecond();
        sessions.entrySet().removeIf(entry -> entry.getValue().expiresAtEpochSecond() <= now);
    }

    private static String configuredValue(String environmentName, String propertyName) {
        String propertyValue = System.getProperty(propertyName);
        if (propertyValue != null && !propertyValue.isBlank()) {
            return propertyValue;
        }
        return System.getenv(environmentName);
    }

    private static String tokenDigest(String token) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest(token));
    }

    private static byte[] digest(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is not available.", impossible);
        }
    }
}
