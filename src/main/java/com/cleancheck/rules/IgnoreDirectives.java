package com.cleancheck.rules;

import com.github.javaparser.ast.body.CompactConstructorDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.comments.LineComment;
import com.cleancheck.analysis.JavaAst;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads suppress directives from two sources:
 *
 * <ol>
 *   <li><b>Line comments</b> — {@code // cleancheck:ignore [Rule, Rule]}
 *       silences findings on its own line and the line right after it;
 *       {@code // cleancheck:ignore-file} silences the whole file.</li>
 *   <li><b>Annotations</b> — {@code @SuppressWarnings("cleancheck:RuleName")}
 *       placed on a method or field declaration suppresses the named rule for
 *       every line inside that declaration.</li>
 * </ol>
 *
 * Without rule names the directive silences every rule.
 */
final class IgnoreDirectives {

    private static final Pattern DIRECTIVE =
            Pattern.compile("^\\s*cleancheck:ignore(-file)?\\b([^\\r\\n]*)");

    private boolean wholeFile;
    private Set<String> wholeFileRules = Set.of();
    private final Map<Integer, Set<String>> byLine = new HashMap<>();

    /** Line ranges suppressed via @SuppressWarnings("cleancheck:…"). */
    private final List<int[]> annotatedRanges = new ArrayList<>();
    /** Rules suppressed per annotated range (index matches annotatedRanges). */
    private final List<Set<String>> annotatedRules = new ArrayList<>();

    static IgnoreDirectives parse(String source) {
        IgnoreDirectives result = new IgnoreDirectives();
        if (source == null) {
            return result;
        }

        // --- 1. Line comments ------------------------------------------------
        if (source.contains("cleancheck:ignore")) {
            Optional<com.github.javaparser.ast.CompilationUnit> parsed = JavaAst.parse(source);
            if (parsed.isPresent()) {
                for (LineComment comment : parsed.get().getAllComments().stream()
                        .filter(c -> c instanceof LineComment)
                        .map(c -> (LineComment) c)
                        .toList()) {
                    recordCommentDirective(result, comment.getContent(),
                            comment.getBegin().map(p -> p.line).orElse(1));
                }
            } else {
                // Fallback when the file has syntax errors so "// cleancheck:ignore-file" can still suppress Parse Error.
                String[] lines = source.split("\\R", -1);
                for (int i = 0; i < lines.length; i++) {
                    int slash = lines[i].indexOf("//");
                    if (slash >= 0) {
                        recordCommentDirective(result, lines[i].substring(slash + 2), i + 1);
                    }
                }
            }
        }

        // --- 2. @SuppressWarnings("cleancheck:…") annotations ----------------
        if (source.contains("SuppressWarnings") && source.contains("cleancheck:")) {
            JavaAst.parse(source).ifPresent(unit -> {
                for (TypeDeclaration<?> type : unit.findAll(TypeDeclaration.class)) {
                    addAnnotatedRange(result, type.getAnnotations(), type);
                }
                for (MethodDeclaration method : unit.findAll(MethodDeclaration.class)) {
                    addAnnotatedRange(result, method.getAnnotations(), method);
                }
                for (ConstructorDeclaration ctor : unit.findAll(ConstructorDeclaration.class)) {
                    addAnnotatedRange(result, ctor.getAnnotations(), ctor);
                }
                for (CompactConstructorDeclaration compact : unit.findAll(CompactConstructorDeclaration.class)) {
                    addAnnotatedRange(result, compact.getAnnotations(), compact);
                }
                for (FieldDeclaration field : unit.findAll(FieldDeclaration.class)) {
                    addAnnotatedRange(result, field.getAnnotations(), field);
                }
            });
        }

        return result;
    }

    private static void recordCommentDirective(IgnoreDirectives result, String content, int line) {
        Matcher m = DIRECTIVE.matcher(content);
        if (!m.find()) {
            return;
        }
        Set<String> rules = parseRuleList(m.group(2));
        if (m.group(1) != null) {
            if (!result.wholeFile) {
                result.wholeFile = true;
                result.wholeFileRules = new HashSet<>(rules);
            } else if (result.wholeFileRules.isEmpty() || rules.isEmpty()) {
                result.wholeFileRules = Set.of(); // Empty set means all rules.
            } else {
                Set<String> merged = new HashSet<>(result.wholeFileRules);
                merged.addAll(rules);
                result.wholeFileRules = merged;
            }
        } else {
            result.byLine.put(line, rules);
        }
    }

    private static void addAnnotatedRange(
            IgnoreDirectives result,
            com.github.javaparser.ast.NodeList<AnnotationExpr> annotations,
            com.github.javaparser.ast.Node node) {
        Set<String> suppressed = extractCleanCheckSuppressed(annotations);
        if (!suppressed.isEmpty()) {
            node.getBegin().ifPresent(begin ->
                    node.getEnd().ifPresent(end -> {
                        result.annotatedRanges.add(new int[]{begin.line, end.line});
                        result.annotatedRules.add(suppressed);
                    }));
        }
    }

    boolean suppresses(int line, String ruleName) {
        String rule = ruleName == null ? "" : ruleName.toLowerCase(Locale.ROOT);

        // whole-file directive
        if (wholeFile && (wholeFileRules.isEmpty() || wholeFileRules.contains(rule))) {
            return true;
        }

        // per-line comment directive (covers this line and the previous)
        for (int candidate : new int[]{line, line - 1}) {
            Set<String> rules = byLine.get(candidate);
            if (rules != null && (rules.isEmpty() || rules.contains(rule))) {
                return true;
            }
        }

        // @SuppressWarnings annotation ranges
        for (int i = 0; i < annotatedRanges.size(); i++) {
            int[] range = annotatedRanges.get(i);
            if (line >= range[0] && line <= range[1]) {
                Set<String> rules = annotatedRules.get(i);
                if (rules.isEmpty() || rules.contains("*") || rules.contains(rule)) {
                    return true;
                }
            }
        }

        return false;
    }

    // -------------------------------------------------------------------------

    private static Set<String> extractCleanCheckSuppressed(
            com.github.javaparser.ast.NodeList<AnnotationExpr> annotations) {
        Set<String> result = new HashSet<>();
        for (AnnotationExpr annotation : annotations) {
            String annName = annotation.getNameAsString();
            if (!annName.equals("SuppressWarnings") && !annName.endsWith(".SuppressWarnings")) {
                continue;
            }
            // @SuppressWarnings("cleancheck:RuleName")
            annotation.findAll(StringLiteralExpr.class).forEach(str -> {
                String value = str.asString();
                if (value.startsWith("cleancheck:")) {
                    String rulePart = value.substring("cleancheck:".length()).trim();
                    if (!rulePart.isEmpty()) {
                        result.add(rulePart.toLowerCase(Locale.ROOT));
                    } else {
                        // "cleancheck:" alone → suppress all CleanCheck rules
                        result.add("*");
                    }
                }
            });
        }
        return result;
    }

    private static Set<String> parseRuleList(String raw) {
        Set<String> rules = new HashSet<>();
        if (raw == null) {
            return rules;
        }
        for (String name : raw.split(",")) {
            String trimmed = name.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty()) {
                rules.add(trimmed);
            }
        }
        return rules;
    }
}
