package com.cleancheck.classmode;

import com.cleancheck.analysis.JavaAst;
import com.cleancheck.analysis.Warning;
import com.cleancheck.application.AnalysisResult;
import com.cleancheck.application.ProjectAnalyzer;
import com.cleancheck.application.SourceDiscovery;
import com.cleancheck.config.RuleConfig;
import com.cleancheck.quality.QualityScore;
import com.cleancheck.rules.CyclomaticComplexityRule;
import com.cleancheck.rules.RuleEngine;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.CompactConstructorDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Scans each direct student-project folder under a class folder
 * and builds ranking + detailed findings per project.
 */
public final class ClassMode {

    private ClassMode() {
    }

    /**
     * One method's name + its cyclomatic complexity score.
     * Sorted by complexity descending so the riskiest methods appear first.
     */
    public record MethodComplexity(String methodName, int complexity) {}

    public static List<ClassReport> analyze(Path classFolder) throws IOException {
        if (!Files.isDirectory(classFolder)) {
            throw new IOException("Class folder does not exist: " + classFolder);
        }

        QualityScore score = new QualityScore();
        ProjectAnalyzer analyzer = new ProjectAnalyzer();
        List<ClassReport> reports = new ArrayList<>();

        try (var children = Files.list(classFolder)) {
            for (Path student : children
                    .filter(Files::isDirectory)
                    // Generated exports live in this folder; never treat them as a student's project.
                    .filter(path -> !path.getFileName().toString().equalsIgnoreCase("reports"))
                    .sorted().toList()) {
                AnalysisResult result = analyzer.analyze(student);
                List<Warning> warnings = result.warnings();
                reports.add(new ClassReport(
                        student.getFileName().toString(),
                        score.calculate(warnings, result.totalSourceLines()),
                        warnings.size(),
                        score.countCritical(warnings),
                        score.countWarnings(warnings),
                        score.countInfo(warnings),
                        warnings
                ));
            }
        }

        reports.sort(Comparator.comparingInt(ClassReport::score).reversed()
                .thenComparing(ClassReport::student));
        return reports;
    }

    /**
     * Returns a map from Java source file path to a list of method complexities,
     * sorted by complexity descending. Only methods above {@code threshold} are included.
     * Callers can pass threshold=1 to get every method.
     */
    public static Map<String, List<MethodComplexity>> methodComplexityBreakdown(
            Path projectRoot, int threshold) throws IOException {

        if (!Files.isDirectory(projectRoot)) {
            throw new IOException("Project folder does not exist: " + projectRoot);
        }

        Map<String, List<MethodComplexity>> result = new TreeMap<>();
        Path root = projectRoot.toAbsolutePath().normalize();
        SourceDiscovery discovery = new SourceDiscovery();
        RuleEngine engine = new RuleEngine(RuleConfig.loadForProject(root));
        List<Path> javaFiles = discovery.discover(root, engine);

        for (Path file : javaFiles) {
            String source = discovery.read(file);
            String relative = SourceDiscovery.relativeName(root, file);

            List<MethodComplexity> methods = new ArrayList<>();

            JavaAst.parse(source).ifPresent(cu -> {
                List<CallableDeclaration<?>> callables = new ArrayList<>();
                callables.addAll(cu.findAll(MethodDeclaration.class));
                callables.addAll(cu.findAll(ConstructorDeclaration.class));

                for (CallableDeclaration<?> callable : callables) {
                    int cc = CyclomaticComplexityRule.complexity(callable);
                    if (cc >= threshold) {
                        methods.add(new MethodComplexity(callable.getNameAsString(), cc));
                    }
                }
                for (CompactConstructorDeclaration compact : cu.findAll(CompactConstructorDeclaration.class)) {
                    int cc = CyclomaticComplexityRule.complexity(compact);
                    if (cc >= threshold) {
                        methods.add(new MethodComplexity(compact.getNameAsString(), cc));
                    }
                }
            });

            if (!methods.isEmpty()) {
                methods.sort(Comparator.comparingInt(MethodComplexity::complexity).reversed());
                result.put(relative, methods);
            }
        }

        return result;
    }

    public static Map<String, Integer> commonRules(Path classFolder) throws IOException {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ClassReport report : analyze(classFolder)) {
            for (Warning warning : report.issues()) {
                counts.merge(warning.getRuleName(), 1, Integer::sum);
            }
        }
        return counts;
    }

    public static Map<String, Integer> commonRules(List<ClassReport> reports) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ClassReport report : reports) {
            for (Warning warning : report.issues()) {
                counts.merge(warning.getRuleName(), 1, Integer::sum);
            }
        }
        return counts;
    }
}
