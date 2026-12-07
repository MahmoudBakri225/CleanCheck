package com.cleancheck.config;

import com.cleancheck.analysis.Severity;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Reads cleancheck.properties (optional).
 * <pre>
 * rules.disabled = Rule One, Rule Two
 * method.maxLines = 40            (also: method.maxParameters, method.maxComplexity,
 *                                  nesting.maxDepth, class.maxLines, duplicate.minStatements)
 * severity.Magic_Number = INFO    (CRITICAL, WARNING or INFO; "_" stands for the space in the rule name)
 * exclude = **&#47;generated/**, **&#47;*Test.java
 * </pre>
 * A single line can also be silenced in source with {@code // cleancheck:ignore [Rule Name, ...]},
 * and a whole file with {@code // cleancheck:ignore-file}.
 * @author KA
 */
public final class RuleConfig {
    public static final String FILE_NAME = "cleancheck.properties";
    private static final String SEVERITY_PREFIX = "severity.";
    private static final String GATE_MIN_SCORE = "quality.gate.minScore";
    private static final String GATE_FAIL_ON_CRITICAL = "quality.gate.failOnCritical";

    public record GateConfig(Integer minScore, Boolean failOnCritical) {
        public static GateConfig empty() {
            return new GateConfig(null, null);
        }
    }

    private RuleConfig() {
    }

    /** Reads optional CI quality-gate defaults from cleancheck.properties. */
    public static GateConfig loadGateConfig(Path projectRoot) {
        String override = System.getProperty("cleancheck.config");
        Path configPath = (override != null && !override.isBlank())
                ? Path.of(override)
                : (projectRoot == null ? Path.of(FILE_NAME) : projectRoot.resolve(FILE_NAME));
        if (!Files.isRegularFile(configPath)) {
            return GateConfig.empty();
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(configPath, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException | IllegalArgumentException ex) {
            return GateConfig.empty();
        }
        Integer minScore = null;
        String rawMin = properties.getProperty(GATE_MIN_SCORE);
        if (rawMin != null && !rawMin.isBlank()) {
            try {
                int parsed = Integer.parseInt(rawMin.trim());
                if (parsed >= 0 && parsed <= 100) {
                    minScore = parsed;
                }
            } catch (NumberFormatException ignored) {
                // ignore invalid score
            }
        }
        Boolean failOnCritical = null;
        String rawFail = properties.getProperty(GATE_FAIL_ON_CRITICAL);
        if (rawFail != null && !rawFail.isBlank()) {
            String trimmed = rawFail.trim().toLowerCase(Locale.ROOT);
            if ("true".equals(trimmed) || "false".equals(trimmed)) {
                failOnCritical = Boolean.parseBoolean(trimmed);
            }
        }
        return new GateConfig(minScore, failOnCritical);
    }

    public static CleanCheckConfig load() {
        return load(Path.of(System.getProperty("cleancheck.config", FILE_NAME)));
    }

    /** Loads the selected project's config, unless an explicit config path was supplied. */
    public static CleanCheckConfig loadForProject(Path projectRoot) {
        String override = System.getProperty("cleancheck.config");
        Path configPath = override == null || override.isBlank()
                ? projectRoot.resolve(FILE_NAME)
                : Path.of(override);
        return load(configPath);
    }

    public static Set<String> loadDisabled() {
        return load().disabled();
    }

    public static Set<String> loadDisabled(Path path) {
        return load(path).disabled();
    }

    /** Invalid or missing entries are ignored, so a typo never stops an analysis. */
    public static CleanCheckConfig load(Path path) {
        if (path == null || !Files.exists(path)) {
            return CleanCheckConfig.defaults();
        }
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException("CleanCheck config path is not a regular file: "
                    + path.toAbsolutePath().normalize());
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException | IllegalArgumentException ex) {
            throw new IllegalStateException("Unable to read CleanCheck config: " + path.toAbsolutePath().normalize(), ex);
        }

        Set<String> disabled = new HashSet<>();
        for (String part : properties.getProperty("rules.disabled", "").split(",")) {
            String name = part.trim();
            if (!name.isEmpty()) {
                disabled.add(name.toLowerCase(Locale.ROOT));
            }
        }

        // Security rules can also be individually disabled via security.rules.disabled
        for (String part : properties.getProperty("security.rules.disabled", "").split(",")) {
            String name = part.trim();
            if (!name.isEmpty()) {
                disabled.add(name.toLowerCase(Locale.ROOT));
            }
        }

        Map<String, Integer> thresholds = new HashMap<>();
        for (String key : CleanCheckConfig.DEFAULT_THRESHOLDS.keySet()) {
            String raw = properties.getProperty(key);
            if (raw != null) {
                try {
                    int value = Integer.parseInt(raw.trim());
                    if (value > 0) {
                        thresholds.put(key, value);
                    }
                } catch (NumberFormatException ignored) {
                    // keep the default
                }
            }
        }

        Map<String, Severity> severities = new HashMap<>();
        for (String key : properties.stringPropertyNames()) {
            if (key.toLowerCase(Locale.ROOT).startsWith(SEVERITY_PREFIX)) {
                // ".properties" keys end at the first space, so "severity.Magic Number" cannot work:
                // write severity.Magic_Number (or Magic-Number, or Magic\\ Number).
                String rule = key.substring(SEVERITY_PREFIX.length()).replace('_', ' ').replace('-', ' ')
                        .trim().toLowerCase(Locale.ROOT);
                try {
                    severities.put(rule, Severity.valueOf(properties.getProperty(key).trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ignored) {
                    // unknown severity: keep the built-in one
                }
            }
        }

        List<String> excludes = new ArrayList<>();
        for (String part : properties.getProperty("exclude", "").split(",")) {
            String glob = part.trim();
            if (!glob.isEmpty()) {
                excludes.add(glob);
            }
        }

        return new CleanCheckConfig(disabled, thresholds, severities, excludes);
    }

    /** Writes a documented default {@code cleancheck.properties} file inside {@code projectDir}. */
    public static Path writeDefaultConfig(Path projectDir, boolean force) throws IOException {
        Path normalized = projectDir.toAbsolutePath().normalize();
        if (!Files.isDirectory(normalized)) {
            throw new IOException("Project folder does not exist: " + normalized);
        }
        Path target = normalized.resolve(FILE_NAME);
        if (Files.exists(target) && !force) {
            throw new IOException(target + " already exists. Pass --force to overwrite.");
        }
        Files.writeString(target, DEFAULT_CONFIG_TEMPLATE, StandardCharsets.UTF_8);
        return target;
    }

    private static final String DEFAULT_CONFIG_TEMPLATE = """
            # ============================================================
            # CleanCheck configuration file
            # Place this file in your project root to customize analysis.
            # ============================================================

            # --- Disable specific quality rules (comma-separated) --------
            # rules.disabled = System Out, Magic Number, Unused Import

            # --- Disable specific OWASP security rules -------------------
            # security.rules.disabled = Information Leak, Insecure Random

            # --- Adjust thresholds ---------------------------------------
            method.maxParameters       = 5
            method.maxLines            = 30
            method.maxComplexity       = 10
            class.maxLines             = 300
            nesting.maxDepth           = 4
            solid.srp.maxPublicMethods = 12
            solid.ocp.maxSwitchEntries = 6
            solid.isp.maxMethods       = 8
            duplicate.minStatements    = 4

            # --- Override severity for a specific rule -------------------
            # severity.Empty_Method = CRITICAL
            # severity.System_Out   = WARNING
            # severity.Magic_Number = INFO

            # --- Exclude paths from analysis (glob patterns) -------------
            # exclude = **/generated/**, **/*Test.java, **/test/**

            # --- CI quality gate -----------------------------------------
            # Used by CiRunner when CLI flags are omitted
            # quality.gate.minScore       = 70
            # quality.gate.failOnCritical = true
            """;
}
