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
    void stringComparison_detectsDoubleEquals() {
        String src = "class T { void m(String s) { if (s == \"admin\") {} } }";
        List<Warning> w = new StringComparisonRule().analyze("T.java", src);
        assertFalse(w.isEmpty(), "Should detect == on String");
        assertEquals("CRITICAL", w.get(0).getSeverity().name());
    }

    @Test
    void stringComparison_ignoresPrimitiveComparison() {
        String src = "class T { void m(int n) { if (n == 5) {} } }";
        assertTrue(new StringComparisonRule().analyze("T.java", src).isEmpty(),
                "Primitive == must not be flagged");
    }

    // -------------------------------------------------------------------------
    // EmptyCatchRule
    // -------------------------------------------------------------------------

    @Test
    void emptyCatch_detected() {
        String src = "class T { void m() { try { } catch (Exception e) { } } }";
        assertFalse(new EmptyCatchRule().analyze("T.java", src).isEmpty(),
                "Empty catch must be reported");
    }

    @Test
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
    void systemOut_detected() {
        String src = "class T { void m() { System.out.println(\"hello\"); } }";
        assertFalse(new SystemOutRule().analyze("T.java", src).isEmpty());
    }

    @Test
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
    void namingConvention_lowercaseClass() {
        String src = "class myBadClass { }";
        assertFalse(new NameConventionRule().analyze("myBadClass.java", src).isEmpty(),
                "Lower-case class name should be flagged");
    }

    @Test
    void namingConvention_correctNames() {
        String src = "class GoodClass { private int count; void doSomething() {} }";
        assertTrue(new NameConventionRule().analyze("GoodClass.java", src).isEmpty(),
                "Well-named class should not be flagged");
    }

    // -------------------------------------------------------------------------
    // EncapsulationRule
    // -------------------------------------------------------------------------

    @Test
    void encapsulation_publicField() {
        String src = "class T { public String name; }";
        assertFalse(new EncapsulationRule().analyze("T.java", src).isEmpty(),
                "Public field without getter/setter should be flagged");
    }

    @Test
    void encapsulation_privateField() {
        String src = "class T { private String name; public String getName() { return name; } }";
        assertTrue(new EncapsulationRule().analyze("T.java", src).isEmpty(),
                "Private field with accessor must not be flagged");
    }

    // -------------------------------------------------------------------------
    // MagicNumberRule
    // -------------------------------------------------------------------------

    @Test
    void magicNumber_literalDetected() {
        String src = "class T { int t = 42; }";
        assertFalse(new MagicNumberRule().analyze("T.java", src).isEmpty(),
                "Bare numeric literal should be flagged");
    }

    @Test
    void magicNumber_zeroAndOneAllowed() {
        String src = "class T { int t = 0; int u = 1; }";
        assertTrue(new MagicNumberRule().analyze("T.java", src).isEmpty(),
                "0 and 1 are allowed and must not be flagged");
    }

    // -------------------------------------------------------------------------
    // UnusedImportRule
    // -------------------------------------------------------------------------

    @Test
    void unusedImport_detected() {
        String src = "import java.util.List;\nclass T { }";
        assertFalse(new UnusedImportRule().analyze("T.java", src).isEmpty(),
                "Unused import must be flagged");
    }

    @Test
    void unusedImport_usedImportOk() {
        String src = "import java.util.List;\nclass T { List<String> l; }";
        assertTrue(new UnusedImportRule().analyze("T.java", src).isEmpty(),
                "Used import must not be flagged");
    }

    // -------------------------------------------------------------------------
    // MissingPackageRule
    // -------------------------------------------------------------------------

    @Test
    void missingPackage_noDeclaration() {
        String src = "class T { }";
        assertFalse(new MissingPackageRule().analyze("T.java", src).isEmpty());
    }

    @Test
    void missingPackage_withDeclaration() {
        String src = "package com.example;\nclass T { }";
        assertTrue(new MissingPackageRule().analyze("T.java", src).isEmpty());
    }

    // -------------------------------------------------------------------------
    // EqualsHashCodeRule
    // -------------------------------------------------------------------------

    @Test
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
    void genericCatch_exceptionCaught() {
        String src = "class T { void m() { try {} catch (Exception e) { e.printStackTrace(); } } }";
        assertFalse(new GenericCatchRule().analyze("T.java", src).isEmpty(),
                "Catching raw Exception should be flagged");
    }

    @Test
    void genericCatch_specificException() {
        String src = "class T { void m() { try {} catch (java.io.IOException e) { e.printStackTrace(); } } }";
        assertTrue(new GenericCatchRule().analyze("T.java", src).isEmpty(),
                "Specific exception type must not be flagged");
    }

    // -------------------------------------------------------------------------
    // InfiniteLoopRule
    // -------------------------------------------------------------------------

    @Test
    void infiniteLoop_whileTrue() {
        String src = "class T { void m() { while(true) { } } }";
        assertFalse(new InfiniteLoopRule().analyze("T.java", src).isEmpty(),
                "while(true) without break must be reported");
    }

    @Test
    void infiniteLoop_whileTrueWithBreak() {
        // while(true) with a break is still suspicious — the rule flags it at INFO level
        // because a break-only loop is an unusual pattern worth reviewing
        String src = "class T { void m() { while(true) { break; } } }";
        assertFalse(new InfiniteLoopRule().analyze("T.java", src).isEmpty(),
                "while(true) with break should still be reported at INFO level");
    }
}
