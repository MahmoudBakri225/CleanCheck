package com.cleancheck.application;

import com.cleancheck.analysis.Warning;
import com.cleancheck.config.RuleConfig;
import com.cleancheck.rules.RuleEngine;
import com.cleancheck.scanner.JavaFileScanner;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * Single source of truth for project analysis.
 * Dashboard, CLI reports and Class Mode use the same scanner/rules pipeline.
 * File discovery and exclude globs are delegated to {@link SourceDiscovery}.
 */
public final class ProjectAnalyzer {

    private final SourceDiscovery discovery;
    private final RuleEngine configuredEngine;

    public ProjectAnalyzer() {
        this.discovery = new SourceDiscovery();
        this.configuredEngine = null;
    }

    /** Uses the given engine, so callers can ignore cleancheck.properties (verification, tests). */
    public ProjectAnalyzer(RuleEngine engine) {
        this.discovery = new SourceDiscovery();
        this.configuredEngine = Objects.requireNonNull(engine, "engine");
    }

    /** Test-friendly constructor with shared scanner/discovery. */
    public ProjectAnalyzer(SourceDiscovery discovery, RuleEngine engine) {
        this.discovery = Objects.requireNonNull(discovery, "discovery");
        this.configuredEngine = engine;
    }

    public AnalysisResult analyze(Path projectRoot) throws IOException {
        return analyze(projectRoot, null);
    }

    /**
     * Analyses the project and reports progress via the optional callback.
     * The callback receives (currentFileIndex/totalFiles, fileName) on each step.
     * Passing {@code null} skips progress reporting entirely.
     */
    public AnalysisResult analyze(Path projectRoot, BiConsumer<String, Double> onProgress) throws IOException {
        if (projectRoot == null) {
            throw new IOException("Project path is required.");
        }

        Path root = projectRoot.toAbsolutePath().normalize();
        RuleEngine engine = configuredEngine == null
                ? new RuleEngine(RuleConfig.loadForProject(root))
                : configuredEngine;
        List<Path> files = discovery.discover(root, engine);
        List<Warning> warnings = new ArrayList<>();
        Map<String, String> sources = new LinkedHashMap<>();
        long totalSourceLines = 0;

        int total = files.size();
        int current = 0;

        for (Path file : files) {
            current++;
            String relative = SourceDiscovery.relativeName(root, file);

            if (onProgress != null) {
                double pct = total == 0 ? 1.0 : (double) current / total;
                onProgress.accept("Analysing " + relative + "  (" + current + " / " + total + ")", pct);
            }

            String source = discovery.read(file);
            sources.put(relative, source);
            totalSourceLines = Math.min(Integer.MAX_VALUE, totalSourceLines + source.lines().count());
            warnings.addAll(engine.analyze(relative, source));
        }

        if (onProgress != null && !files.isEmpty()) {
            onProgress.accept("Running project-wide rules…", 0.95);
        }
        warnings.addAll(engine.analyzeProject(sources));

        if (onProgress != null) {
            onProgress.accept("Done.", 1.0);
        }

        return new AnalysisResult(root, files, deduplicate(warnings), (int) totalSourceLines);
    }

    /**
     * Drops findings that are identical (same file, line, rule, severity and message), keeping the
     * first occurrence and the original order. Done here so the dashboard, HTML/PDF/JSON/SARIF/CSV
     * reports, the CI gate and the score all count the same findings.
     */
    public static List<Warning> deduplicate(List<Warning> warnings) {
        Map<String, Warning> unique = new LinkedHashMap<>();
        for (Warning w : warnings) {
            String key = w.getFileName() + "|" + w.getLineNumber() + "|" + w.getRuleName()
                    + "|" + w.getSeverity() + "|" + w.getMessage();
            unique.putIfAbsent(key, w);
        }
        return new ArrayList<>(unique.values());
    }

    public JavaFileScanner scanner() {
        return discovery.scanner();
    }

    /** Returns the injected engine, or an application-default engine for introspection. */
    public RuleEngine engine() {
        return configuredEngine == null ? new RuleEngine() : configuredEngine;
    }

}
