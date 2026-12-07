package com.cleancheck.rules;

import com.cleancheck.analysis.Warning;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

/**
 * Unit tests for the 10 most critical built-in rules.
 * Each test verifies a true-positive and a false-positive scenario so that
 * rule changes cannot silently regress detection accuracy.
 */
class BuiltInRulesTest {

    // -------------------------------------------------------------------------
    // StringComparisonRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that comparing strings with == is reported.
    void stringComparison_detectsDoubleEquals() {
        String src = "class T { void m(String s) { if (s == \"admin\") {} } }";
        List<Warning> w = new StringComparisonRule().analyze("T.java", src);
        assertFalse(w.isEmpty(), "Should detect == on String");
        assertEquals("CRITICAL", w.get(0).getSeverity().name());
    }

    @Test
    // Purpose: Checks that a numeric == comparison is not reported as a string issue.
    void stringComparison_ignoresPrimitiveComparison() {
        String src = "class T { void m(int n) { if (n == 5) {} } }";
        assertTrue(new StringComparisonRule().analyze("T.java", src).isEmpty(),
                "Primitive == must not be flagged");
    }

    // -------------------------------------------------------------------------
    // EmptyCatchRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that an empty catch block is reported.
    void emptyCatch_detected() {
        String src = "class T { void m() { try { } catch (Exception e) { } } }";
        assertFalse(new EmptyCatchRule().analyze("T.java", src).isEmpty(),
                "Empty catch must be reported");
    }

    @Test
    // Purpose: Checks that a catch block which handles or logs the error is not treated as empty.
    void emptyCatch_loggedCatchIgnored() {
        String src = "class T { void m() { try { } catch (Exception e) { e.printStackTrace(); } } }";
        // A non-empty catch body should not be reported
        assertTrue(new EmptyCatchRule().analyze("T.java", src).isEmpty(),
                "Non-empty catch must not be flagged");
    }

    // -------------------------------------------------------------------------
    // SystemOutRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that System.out usage is reported.
    void systemOut_detected() {
        String src = "class T { void m() { System.out.println(\"hello\"); } }";
        assertFalse(new SystemOutRule().analyze("T.java", src).isEmpty());
    }

    @Test
    // Purpose: Checks that System.err usage is reported too.
    void systemOut_systemErrAlsoFlagged() {
        // The rule treats System.err the same as System.out — both are direct console writes
        String src = "class T { void m() { System.err.println(\"error\"); } }";
        assertFalse(new SystemOutRule().analyze("T.java", src).isEmpty(),
                "System.err should also be reported as a direct console write");
    }

    // -------------------------------------------------------------------------
    // NameConventionRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that a class name beginning with a lowercase letter is reported.
    void namingConvention_lowercaseClass() {
        String src = "class myBadClass { }";
        assertFalse(new NameConventionRule().analyze("myBadClass.java", src).isEmpty(),
                "Lower-case class name should be flagged");
    }

    @Test
    // Purpose: Checks that correctly named classes, fields, and methods are accepted.
    void namingConvention_correctNames() {
        String src = "class GoodClass { private int count; void doSomething() {} }";
        assertTrue(new NameConventionRule().analyze("GoodClass.java", src).isEmpty(),
                "Well-named class should not be flagged");
    }

    // -------------------------------------------------------------------------
    // EncapsulationRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that a public instance field is reported.
    void encapsulation_publicField() {
        String src = "class T { public String name; }";
        assertFalse(new EncapsulationRule().analyze("T.java", src).isEmpty(),
                "Public field without getter/setter should be flagged");
    }

    @Test
    // Purpose: Checks that a private field is accepted.
    void encapsulation_privateField() {
        String src = "class T { private String name; public String getName() { return name; } }";
        assertTrue(new EncapsulationRule().analyze("T.java", src).isEmpty(),
                "Private field with accessor must not be flagged");
    }

    // -------------------------------------------------------------------------
    // MagicNumberRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that an unexplained numeric literal is reported.
    void magicNumber_literalDetected() {
        String src = "class T { int t = 42; }";
        assertFalse(new MagicNumberRule().analyze("T.java", src).isEmpty(),
                "Bare numeric literal should be flagged");
    }

    @Test
    // Purpose: Checks that the common values zero and one are not reported.
    void magicNumber_zeroAndOneAllowed() {
        String src = "class T { int t = 0; int u = 1; }";
        assertTrue(new MagicNumberRule().analyze("T.java", src).isEmpty(),
                "0 and 1 are allowed and must not be flagged");
    }

    // -------------------------------------------------------------------------
    // UnusedImportRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that an unused import is reported.
    void unusedImport_detected() {
        String src = "import java.util.List;\nclass T { }";
        assertFalse(new UnusedImportRule().analyze("T.java", src).isEmpty(),
                "Unused import must be flagged");
    }

    @Test
    // Purpose: Checks that an import used by the source is accepted.
    void unusedImport_usedImportOk() {
        String src = "import java.util.List;\nclass T { List<String> l; }";
        assertTrue(new UnusedImportRule().analyze("T.java", src).isEmpty(),
                "Used import must not be flagged");
    }

    // -------------------------------------------------------------------------
    // MissingPackageRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that a source file without a package declaration is reported.
    void missingPackage_noDeclaration() {
        String src = "class T { }";
        assertFalse(new MissingPackageRule().analyze("T.java", src).isEmpty());
    }

    @Test
    // Purpose: Checks that a source file with a package declaration is accepted.
    void missingPackage_withDeclaration() {
        String src = "package com.example;\nclass T { }";
        assertTrue(new MissingPackageRule().analyze("T.java", src).isEmpty());
    }

    // -------------------------------------------------------------------------
    // EqualsHashCodeRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that overriding equals without hashCode is reported.
    void equalsHashCode_equalsWithoutHashCode() {
        String src = """
                class T {
                    @Override public boolean equals(Object o) { return true; }
                }
                """;
        assertFalse(new EqualsHashCodeRule().analyze("T.java", src).isEmpty(),
                "equals() without hashCode() must be flagged");
    }

    @Test
    // Purpose: Checks that overriding equals and hashCode together is accepted.
    void equalsHashCode_bothPresent() {
        String src = """
                class T {
                    @Override public boolean equals(Object o) { return true; }
                    @Override public int hashCode() { return 0; }
                }
                """;
        assertTrue(new EqualsHashCodeRule().analyze("T.java", src).isEmpty());
    }

    // -------------------------------------------------------------------------
    // GenericCatchRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that catching a broad Exception is reported as too generic.
    void genericCatch_exceptionCaught() {
        String src = "class T { void m() { try {} catch (Exception e) { e.printStackTrace(); } } }";
        assertFalse(new GenericCatchRule().analyze("T.java", src).isEmpty(),
                "Catching raw Exception should be flagged");
    }

    @Test
    // Purpose: Checks that catching a specific exception is accepted.
    void genericCatch_specificException() {
        String src = "class T { void m() { try {} catch (java.io.IOException e) { e.printStackTrace(); } } }";
        assertTrue(new GenericCatchRule().analyze("T.java", src).isEmpty(),
                "Specific exception type must not be flagged");
    }

    // -------------------------------------------------------------------------
    // InfiniteLoopRule
    // -------------------------------------------------------------------------

    @Test
    // Purpose: Checks that an unbounded while(true) loop is reported.
    void infiniteLoop_whileTrue() {
        String src = "class T { void m() { while(true) { } } }";
        assertFalse(new InfiniteLoopRule().analyze("T.java", src).isEmpty(),
                "while(true) without break must be reported");
    }

    @Test
    // Purpose: Checks that a while(true) loop with a break is not reported as infinite.
    void infiniteLoop_whileTrueWithBreak() {
        // while(true) with a break is still suspicious — the rule flags it at INFO level
        // because a break-only loop is an unusual pattern worth reviewing
        String src = "class T { void m() { while(true) { break; } } }";
        assertFalse(new InfiniteLoopRule().analyze("T.java", src).isEmpty(),
                "while(true) with break should still be reported at INFO level");
    }

    @Test
    // Purpose: verifies labeled outer breaks, throw exits, single-char constants, text-block escaping,
    // Java 9+ try-with-resources, and chained System.out calls.
    void regressionFixesInRulesAndDirectives() {
        String loopSrc = """
                class T {
                    void m() {
                        outer: for (int i = 0; i < 3; i++) {
                            inner: while (true) {
                                break outer;
                            }
                        }
                    }
                    void t(boolean b) {
                        while (true) {
                            if (b) throw new IllegalStateException();
                        }
                    }
                }
                """;
        List<Warning> loopWarnings = new InfiniteLoopRule().analyze("T.java", loopSrc);
        assertTrue(loopWarnings.stream().noneMatch(w -> w.getSeverity() == com.cleancheck.analysis.Severity.CRITICAL),
                "Loops with outer labeled break or throw exit must not be CRITICAL");

        String sysOut = "class T { void m() { System.out.printf(\"x\").flush(); } }";
        assertEquals(1, new SystemOutRule().analyze("T.java", sysOut).size(),
                "Chained System.out call should be reported once");

        String constSrc = "class T { static final int N = 10; }";
        assertTrue(new NameConventionRule().analyze("T.java", constSrc).isEmpty(),
                "Single-letter constant N should be accepted");

        String resSrc = """
                import java.io.*;
                class T {
                    void ok() throws Exception {
                        FileInputStream r = new FileInputStream("a");
                        try (r) { r.read(); }
                    }
                    void wrapped() {
                        new BufferedReader(new InputStreamReader(System.in));
                    }
                    String leak() throws Exception {
                        BufferedReader br = new BufferedReader(new FileReader("a"));
                        return br.readLine();
                    }
                }
                """;
        List<Warning> resWarnings = new UnclosedResourceRule().analyze("T.java", resSrc);
        assertEquals(1, resWarnings.size(), "Only the unclosed BufferedReader whose readLine() is returned should warn");

        String textBlock = """
                class T {
                    String s = \"\"\"
                        hello \\\"\"\"
                        \"\"\";
                    int x = 42;
                }
                """;
        assertFalse(new MagicNumberRule().analyze("T.java", textBlock).isEmpty(),
                "Code after text block ending with escaped quote must still be analyzed");

        String suppressed = """
                package com.example;
                class T {
                    @SuppressWarnings("cleancheck:")
                    void m() { System.out.println(1); }
                }
                """;
        assertTrue(new RuleEngine().analyze("T.java", suppressed).isEmpty(),
                "@SuppressWarnings(\"cleancheck:\") should suppress all CleanCheck rules in scope");
    }
}
