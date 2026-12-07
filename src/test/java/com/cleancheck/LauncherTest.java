package com.cleancheck;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LauncherTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void helpFlagPrintsAvailableModes() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        boolean handled = Launcher.handleHelpOrVersion("--help", new PrintStream(buffer, true, StandardCharsets.UTF_8));
        String output = buffer.toString(StandardCharsets.UTF_8);

        assertTrue(handled);
        assertTrue(output.contains("Usage:"));
        assertTrue(output.contains("web [project] [port]"));
        assertTrue(output.contains("classmode"));
        assertTrue(output.contains("ide"));
        assertTrue(output.contains("init"));
        assertTrue(output.contains("reset-history"));
    }

    @Test
    void versionFlagPrintsCleanCheckVersion() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        boolean handled = Launcher.handleHelpOrVersion("--version", new PrintStream(buffer, true, StandardCharsets.UTF_8));
        String output = buffer.toString(StandardCharsets.UTF_8);

        assertTrue(handled);
        assertTrue(output.contains("CleanCheck 1.0.0"));
    }

    @Test
    void looksLikeProjectArgsRecognizesDirectoriesAndPathsOnly() {
        assertTrue(Launcher.looksLikeProjectArgs(new String[]{"."}));
        assertTrue(Launcher.looksLikeProjectArgs(new String[]{"/path/to/project"}));
        assertTrue(Launcher.looksLikeProjectArgs(new String[]{temporaryDirectory.toString()}));
        assertTrue(Launcher.looksLikeProjectArgs(new String[]{"myProject", "--analyze-only"}));
        assertFalse(Launcher.looksLikeProjectArgs(new String[]{"unknown-mode"}));
    }

    @Test
    void withAnalyzeOnlyAppendsFlagOnlyOnce() {
        assertArrayEquals(new String[]{".", "--analyze-only"}, Launcher.withAnalyzeOnly(new String[]{"."}));
        assertArrayEquals(new String[]{".", "--analyze-only"},
                Launcher.withAnalyzeOnly(new String[]{".", "--analyze-only"}));
    }
}
