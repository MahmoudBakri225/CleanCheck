package com.cleancheck.fix;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FixEngineUnitTest {
    @TempDir Path temp;

    @Test
    // Purpose: confirms only recognized rules and supported finding descriptions are eligible for auto-fix.
    void supportsOnlyKnownAutomaticFixRules() {
        assertTrue(FixEngine.supportsAutomaticFix("System Out", null));
        assertTrue(FixEngine.supportsAutomaticFix("Information Leak", "printStackTrace should be replaced"));
        assertFalse(FixEngine.supportsAutomaticFix("Information Leak", "secret exposure"));
        assertFalse(FixEngine.supportsAutomaticFix("Unknown Rule", "anything"));
        assertFalse(FixEngine.supportsAutomaticFix(null, "anything"));
    }

    @Test
    // Purpose: verifies the fix preview reports eligibility without changing the source file.
    void dryRunReportsWhetherExactFindingCanBeFixedWithoutWriting() throws Exception {
        Path source = temp.resolve("Sample.java");
        String original = "import java.util.List;\nclass Sample {}\n";
        Files.writeString(source, original);

        assertTrue(new FixEngine().canFix(source, "Unused Import", 1));
        assertEquals(original, Files.readString(source));
    }

    @Test
    // Purpose: verifies applying an unused-import fix changes only the requested import line.
    void applyFixChangesOnlyTheRequestedUnusedImportLine() throws Exception {
        Path source = temp.resolve("Sample.java");
        Files.writeString(source, "import java.util.List;\nclass Sample {}\n");

        var result = new FixEngine().applyFix(source, "Unused Import", 1);

        assertTrue(result.getFirst().isFixed());
        assertFalse(Files.readString(source).contains("import java.util.List;"));
        assertTrue(Files.readString(source).contains("class Sample {}"));
    }

    @Test
    // Purpose: verifies unsupported fixes are rejected and leave source text unchanged.
    void unsupportedOrOutOfRangeFixDoesNotChangeFile() throws Exception {
        Path source = temp.resolve("Sample.java");
        String original = "class Sample {}\n";
        Files.writeString(source, original);

        assertFalse(new FixEngine().canFix(source, "Unknown Rule", 1));
        var result = new FixEngine().applyFix(source, "Unknown Rule", 1);

        assertFalse(result.getFirst().isFixed());
        assertEquals(original, Files.readString(source));
    }
}
