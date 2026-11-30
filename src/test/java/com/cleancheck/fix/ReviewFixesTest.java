package com.cleancheck.fix;

import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;
import com.cleancheck.quality.QualityScore;
import com.cleancheck.rules.EqualsHashCodeRule;
import com.cleancheck.rules.Rule;
import com.cleancheck.rules.UnclosedResourceRule;
import com.cleancheck.security.SecurityRules;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReviewFixesTest {

    private static long security(String rule, String source) {
        return SecurityRules.all().stream()
                .filter(r -> r.getName().equals(rule))
                .mapToLong((Rule r) -> r.analyze("T.java", source).size())
                .sum();
    }

    @Test
    // Purpose: Checks that recognized security rule names receive the intended score weighting.
    void securityRuleNamesCarryTheirWeight() {
        QualityScore score = new QualityScore();
        int plain = score.calculate(List.of(w("Unlisted Rule")), 100);
        for (String rule : List.of("Hardcoded Secret", "Disabled Certificate Check", "XML External Entity")) {
            assertTrue(score.calculate(List.of(w(rule)), 100) < plain, rule + " must weigh more than default");
        }
    }

    private static Warning w(String rule) {
        return new Warning("T.java", 1, rule, Severity.CRITICAL, "m", "s");
    }

    @Test
    // Purpose: Checks that a file path built from user-controlled input is reported.
    void pathTraversal_newFile() {
        assertEquals(1, (int) security("Path Traversal",
                "import java.io.File; class T { File m(String userFile) { return new File(\"up/\" + userFile); } }"));
    }

    @Test
    // Purpose: Checks that one path traversal pattern creates only one finding.
    void pathTraversal_reportedOnce() {
        assertEquals(1, (int) security("Path Traversal",
                "import java.io.*; class T { void m(String userPath) throws Exception {"
                + " File f = new File(\"/d/\" + userPath); new FileInputStream(f).close(); } }"));
    }

    @Test
    // Purpose: Checks that a fixed, non-user-controlled file path is accepted.
    void pathTraversal_constantFileIgnored() {
        assertEquals(0, (int) security("Path Traversal",
                "import java.io.File; class T { File m() { return new File(\"config.txt\"); } }"));
    }

    @Test
    // Purpose: Checks that java.util.Random is reported when used for a security-sensitive reset code.
    void insecureRandom_resetCode() {
        assertEquals(1, (int) security("Insecure Random",
                "class T { int resetCode() { java.util.Random r = new java.util.Random(); return r.nextInt(9); } }"));
    }

    @Test
    // Purpose: Checks that an object input stream which is not closed is reported.
    void unclosed_readAndDropped() {
        assertEquals(1, new UnclosedResourceRule().analyze("T.java",
                "import java.io.*; class T { Object m(InputStream in) throws Exception {"
                + " return new ObjectInputStream(in).readObject(); } }").size());
    }

    @Test
    // Purpose: Checks that identity comparison inside equals is accepted.
    void identityEqualsAccepted() {
        assertEquals(0, new EqualsHashCodeRule().analyze("T.java",
                "class T { public boolean equals(Object o) { return this == o; } }").size());
    }

    @Test
    // Purpose: Checks that the console-output fix converts the call without an unnecessary String.valueOf.
    void systemOutFix_noRedundantValueOf() {
        String src = "class T {\n    void m(String n) {\n        System.out.println(\"Hi \" + n);\n    }\n}\n";
        String out = new SourceLineFixes().fixSystemOutLine(src, 3, java.nio.file.Path.of("T.java"));
        assertTrue(out.contains(".info(\"Hi \" + n);"), out);
    }

    @Test
    // Purpose: Checks that the console-output fix preserves String.valueOf for non-string values.
    void systemOutFix_keepsValueOfForNonStrings() {
        String src = "class T {\n    void m(int n) {\n        System.out.println(\"ab\".length() + n);\n    }\n}\n";
        String out = new SourceLineFixes().fixSystemOutLine(src, 3, java.nio.file.Path.of("T.java"));
        assertTrue(out.contains("String.valueOf("), out);
    }

    @Test
    // Purpose: Checks that the magic-number fix extracts a named constant.
    void magicNumberFix_namesThreshold() {
        String src = "class T {\n    boolean m(int age) {\n        return age > 18;\n    }\n}\n";
        String out = new SourceLineFixes().fixMagicNumber(src, 3);
        assertTrue(out.contains("AGE_THRESHOLD = 18;") && out.contains("age > AGE_THRESHOLD"), out);
    }
}
