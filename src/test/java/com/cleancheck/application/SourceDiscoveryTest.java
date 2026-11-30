package com.cleancheck.application;

import com.cleancheck.config.CleanCheckConfig;
import com.cleancheck.rules.RuleEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SourceDiscoveryTest {
    @TempDir Path temp;
    private String oldUserHome;

    @BeforeEach
    void isolatePluginDirectory() {
        oldUserHome = System.getProperty("user.home");
        System.setProperty("user.home", temp.toString());
    }

    @AfterEach
    void restoreUserHome() {
        if (oldUserHome == null) System.clearProperty("user.home");
        else System.setProperty("user.home", oldUserHome);
    }

    private static RuleEngine engine(List<String> excludes) {
        return new RuleEngine(new CleanCheckConfig(Set.of(), Map.of(), Map.of(), excludes));
    }

    @Test
    // Purpose: verifies discovery returns Java files while ignoring unrelated file types.
    void discoversJavaFilesAndIgnoresNonJavaFiles() throws Exception {
        Path root = Files.createDirectory(temp.resolve("project"));
        Files.createDirectories(root.resolve("src/main"));
        Files.writeString(root.resolve("src/main/A.java"), "class A {}\n");
        Files.writeString(root.resolve("src/main/readme.txt"), "ignore me\n");

        List<Path> found = new SourceDiscovery().discover(root, engine(List.of()));

        assertEquals(1, found.size());
        assertEquals("A.java", found.getFirst().getFileName().toString());
    }

    @Test
    // Purpose: verifies configured path globs exclude generated source files.
    void appliesConfiguredExcludeGlob() throws Exception {
        Path root = Files.createDirectory(temp.resolve("project"));
        Files.createDirectories(root.resolve("src/generated"));
        Files.createDirectories(root.resolve("src/main"));
        Files.writeString(root.resolve("src/generated/Generated.java"), "class Generated {}\n");
        Files.writeString(root.resolve("src/main/Keep.java"), "class Keep {}\n");

        List<Path> found = new SourceDiscovery().discover(root, engine(List.of("src/generated/**")));

        assertEquals(1, found.size());
        assertEquals("Keep.java", found.getFirst().getFileName().toString());
    }

    @Test
    // Purpose: verifies discovery fails clearly when the requested project folder is missing.
    void rejectsMissingProjectDirectory() {
        Path missing = temp.resolve("does-not-exist");
        assertThrows(IOException.class, () -> new SourceDiscovery().discover(missing, engine(List.of())));
    }

    @Test
    // Purpose: keeps stored relative paths platform-independent by using forward slashes.
    void relativeNameUsesForwardSlashes() {
        Path root = temp.resolve("project").toAbsolutePath().normalize();
        Path source = root.resolve("src/main/A.java");
        assertEquals("src/main/A.java", SourceDiscovery.relativeName(root, source));
    }

    @Test
    // Purpose: verifies the source reader returns the contents of the selected Java file.
    void readReturnsSourceText() throws Exception {
        Path source = temp.resolve("A.java");
        Files.writeString(source, "class A {}\n");
        assertTrue(new SourceDiscovery().read(source).contains("class A"));
    }
}
