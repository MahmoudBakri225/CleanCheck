package com.cleancheck.security;

import com.cleancheck.analysis.Warning;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;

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
    // Purpose: Checks that building SQL with untrusted string concatenation is reported.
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
    // Purpose: Checks that a parameterized PreparedStatement is accepted.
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
    // Purpose: Checks that a hardcoded non-empty password is reported.
    void hardcodedSecret_passwordField() {
        // A setter named "setPassword" with a real string literal must be flagged
        String src = "package test; class T { void init(Object ds) { ds.setPassword(\"hunter2\"); } }";
        List<Warning> w = runRule("Hardcoded Secret", src);
        assertFalse(w.isEmpty(), "setPassword() with literal must be flagged");
    }

    @Test
    // Purpose: Checks that an empty password value is not treated as a hardcoded secret.
    void hardcodedSecret_emptyString_notFlagged() {
        // An empty string is clearly a placeholder — the rule should ignore it
        String src = "package test; class T { void init(Object ds) { ds.setPassword(\"\"); } }";
        assertTrue(runRule("Hardcoded Secret", src).isEmpty());
    }

    @Test
    @DisplayName("[TC-023] Default XML parser is reported once as CWE-611")
    void xxe_defaultParserIsReportedOncePerMethod() {
        String source = """
                import javax.xml.parsers.DocumentBuilderFactory;
                class XmlReader {
                    void read() throws Exception {
                        DocumentBuilderFactory.newInstance().newDocumentBuilder();
                    }
                }
                """;

        List<Warning> findings = runRule("XML External Entity", source);

        assertEquals(1, findings.size(), "A factory-to-builder chain should create one finding, not duplicates.");
        assertEquals("XML External Entity", findings.getFirst().getRuleName());
        assertEquals("CRITICAL", findings.getFirst().getSeverity().name());
        assertTrue(findings.getFirst().getMessage().contains("CWE-611"));
    }

    // -------------------------------------------------------------------------
    // Weak Cryptography
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that the weak MD5 algorithm is reported.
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
    // Purpose: Checks that SHA-256 is accepted by the weak-cryptography rule.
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
    // Purpose: Checks that passing a variable to Runtime.exec is reported.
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
    // Purpose: Checks that Java object deserialization from an input stream is reported.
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
    // Purpose: Checks that printing a stack trace is reported as possible information leakage.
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

    @Test
    // Purpose: verifies RSA/ECB placeholder is accepted, cross-method flow does not leak, and comment hardening is ignored.
    void regressionFixesInSecurityRules() {
        String rsa = """
                import javax.crypto.Cipher;
                class T {
                    Cipher ok() throws Exception {
                        return Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
                    }
                }
                """;
        assertTrue(runRule("Weak Cryptography", rsa).isEmpty(),
                "Standard RSA/ECB transform should not be flagged as ECB weakness");

        String isolatedMethods = """
                import java.sql.*;
                class T {
                    public void untrusted(String id) {}
                    void safe(Connection c) throws Exception {
                        String id = "fixed";
                        Statement s = c.createStatement();
                        s.executeQuery("SELECT * FROM t WHERE id=" + id);
                    }
                }
                """;
        // Wait: built() still sees '+' concat with non-constant local `id`, so check Flow taint origin:
        List<Warning> flowWarnings = runRule("SQL Injection", isolatedMethods);
        assertTrue(flowWarnings.stream().noneMatch(w -> w.getMessage().contains("parameter 'id'")),
                "Parameter 'id' from untrusted() must not pollute unrelated safe()");

        String commentBypassXxe = """
                import javax.xml.parsers.DocumentBuilderFactory;
                class T {
                    void parse() throws Exception {
                        // disallow-doctype-decl
                        DocumentBuilderFactory.newInstance().newDocumentBuilder();
                    }
                }
                """;
        assertEquals(1, runRule("XML External Entity", commentBypassXxe).size(),
                "Comment mentioning disallow-doctype-decl must not suppress XXE");
    }
}
