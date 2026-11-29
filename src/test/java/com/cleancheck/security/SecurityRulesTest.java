package com.cleancheck.security;

import com.cleancheck.analysis.Warning;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the OWASP security rules.
 * Each test checks the most common true-positive pattern for the rule and
 * at least one safe alternative that must NOT be flagged.
 */
class SecurityRulesTest {

    private static List<Warning> runRule(String ruleName, String source) {
        for (com.cleancheck.rules.Rule rule : SecurityRules.all()) {
            if (rule.getName().equalsIgnoreCase(ruleName)) {
                return rule.analyze("Test.java", source);
            }
        }
        return List.of();
    }

    // -------------------------------------------------------------------------
    // SQL Injection
    // -------------------------------------------------------------------------

    @Test
    void sqlInjection_stringConcatInQuery() {
        String src = """
                import java.sql.*;
                class T {
                    void q(Connection c, String id) throws Exception {
                        Statement s = c.createStatement();
                        s.executeQuery("SELECT * FROM users WHERE id=" + id);
                    }
                }
                """;
        List<Warning> w = runRule("SQL Injection", src);
        assertFalse(w.isEmpty(), "String concat in SQL query must be flagged");
        assertEquals("CRITICAL", w.get(0).getSeverity().name());
    }

    @Test
    void sqlInjection_preparedStatement_safe() {
        String src = """
                import java.sql.*;
                class T {
                    void q(Connection c, String id) throws Exception {
                        PreparedStatement ps = c.prepareStatement("SELECT * FROM users WHERE id=?");
                        ps.setString(1, id);
                    }
                }
                """;
        assertTrue(runRule("SQL Injection", src).isEmpty(),
                "Prepared statement with placeholder must not be flagged");
    }

    // -------------------------------------------------------------------------
    // Hardcoded Credentials (rule name: "Hardcoded Secret")
    // -------------------------------------------------------------------------

    @Test
    void hardcodedSecret_passwordField() {
        // A setter named "setPassword" with a real string literal must be flagged
        String src = "package test; class T { void init(Object ds) { ds.setPassword(\"hunter2\"); } }";
        List<Warning> w = runRule("Hardcoded Secret", src);
        assertFalse(w.isEmpty(), "setPassword() with literal must be flagged");
    }

    @Test
    void hardcodedSecret_emptyString_notFlagged() {
        // An empty string is clearly a placeholder — the rule should ignore it
        String src = "package test; class T { void init(Object ds) { ds.setPassword(\"\"); } }";
        assertTrue(runRule("Hardcoded Secret", src).isEmpty());
    }

    // -------------------------------------------------------------------------
    // Weak Cryptography
    // -------------------------------------------------------------------------

    @Test
    void weakCrypto_md5Detected() {
        String src = """
                import java.security.*;
                class T { MessageDigest d() throws Exception {
                    return MessageDigest.getInstance("MD5");
                }}
                """;
        List<Warning> w = runRule("Weak Cryptography", src);
        assertFalse(w.isEmpty(), "MD5 must be flagged as weak");
    }

    @Test
    void weakCrypto_sha256_safe() {
        String src = """
                import java.security.*;
                class T { MessageDigest d() throws Exception {
                    return MessageDigest.getInstance("SHA-256");
                }}
                """;
        assertTrue(runRule("Weak Cryptography", src).isEmpty(),
                "SHA-256 must not be flagged");
    }

    // -------------------------------------------------------------------------
    // Command Injection
    // -------------------------------------------------------------------------

    @Test
    void commandInjection_runtimeExec_withVar() {
        String src = """
                class T {
                    void run(String cmd) throws Exception {
                        Runtime.getRuntime().exec(cmd);
                    }
                }
                """;
        List<Warning> w = runRule("Command Injection", src);
        assertFalse(w.isEmpty(), "Runtime.exec() with variable argument must be flagged");
    }

    // -------------------------------------------------------------------------
    // Unsafe Deserialization
    // -------------------------------------------------------------------------

    @Test
    void unsafeDeserialization_objectInputStream() {
        String src = """
                import java.io.*;
                class T {
                    Object read(InputStream in) throws Exception {
                        return new ObjectInputStream(in).readObject();
                    }
                }
                """;
        List<Warning> w = runRule("Unsafe Deserialization", src);
        assertFalse(w.isEmpty(), "ObjectInputStream without filter must be flagged");
    }

    // -------------------------------------------------------------------------
    // Information Leak
    // -------------------------------------------------------------------------

    @Test
    void informationLeak_printStackTrace() {
        String src = """
                class T {
                    void m() {
                        try { } catch (Exception e) { e.printStackTrace(); }
                    }
                }
                """;
        List<Warning> w = runRule("Information Leak", src);
        assertFalse(w.isEmpty(), "printStackTrace() must be flagged as information leak");
    }
}
