package com.cleancheck.rules;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.CompactConstructorDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.expr.BinaryExpr;
import com.github.javaparser.ast.expr.ConditionalExpr;
import com.github.javaparser.ast.stmt.CatchClause;
import com.github.javaparser.ast.stmt.DoStmt;
import com.github.javaparser.ast.stmt.ForEachStmt;
import com.github.javaparser.ast.stmt.ForStmt;
import com.github.javaparser.ast.stmt.IfStmt;
import com.github.javaparser.ast.stmt.SwitchEntry;
import com.github.javaparser.ast.stmt.WhileStmt;
import com.cleancheck.analysis.JavaAst;
import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;

import java.util.ArrayList;
import java.util.List;

/** Cyclomatic complexity: 1 + the number of decision points in a method or constructor. */
public class CyclomaticComplexityRule implements Rule {

    private final int max;

    public CyclomaticComplexityRule() {
        this(10);
    }

    public CyclomaticComplexityRule(int max) {
        this.max = max;
    }

    @Override
    public String getName() {
        return "Cyclomatic Complexity";
    }

    @Override
    public List<Warning> analyze(String fileName, String source) {
        List<Warning> warnings = new ArrayList<>();

        JavaAst.parse(source).ifPresent(cu -> {
            List<CallableDeclaration<?>> callables = new ArrayList<>();
            callables.addAll(cu.findAll(MethodDeclaration.class));
            callables.addAll(cu.findAll(ConstructorDeclaration.class));
            for (CallableDeclaration<?> callable : callables) {
                int complexity = complexity(callable);
                if (complexity > max) {
                    warnings.add(new Warning(
                            fileName,
                            JavaAst.line(callable),
                            getName(),
                            Severity.WARNING,
                            "'" + callable.getNameAsString() + "' has cyclomatic complexity " + complexity
                                    + " (limit " + max + ").",
                            "Extract branches into smaller methods or simplify the conditions."
                    ));
                }
            }
            for (CompactConstructorDeclaration compact : cu.findAll(CompactConstructorDeclaration.class)) {
                int complexity = complexity(compact);
                if (complexity > max) {
                    warnings.add(new Warning(
                            fileName,
                            JavaAst.line(compact),
                            getName(),
                            Severity.WARNING,
                            "'" + compact.getNameAsString() + "' has cyclomatic complexity " + complexity
                                    + " (limit " + max + ").",
                            "Extract branches into smaller methods or simplify the conditions."
                    ));
                }
            }
        });

        return warnings;
    }

    public static int complexity(CallableDeclaration<?> callable) {
        return complexity((Node) callable);
    }

    public static int complexity(Node callable) {
        int count = 1;
        count += owned(callable, IfStmt.class);
        count += owned(callable, ForStmt.class);
        count += owned(callable, ForEachStmt.class);
        count += owned(callable, WhileStmt.class);
        count += owned(callable, DoStmt.class);
        count += owned(callable, CatchClause.class);
        count += owned(callable, ConditionalExpr.class);
        count += (int) callable.findAll(SwitchEntry.class).stream()
                .filter(entry -> enclosingCallable(entry) == callable)
                .filter(entry -> !entry.getLabels().isEmpty())
                .count();
        count += (int) callable.findAll(BinaryExpr.class).stream()
                .filter(binary -> enclosingCallable(binary) == callable)
                .filter(b -> b.getOperator() == BinaryExpr.Operator.AND
                        || b.getOperator() == BinaryExpr.Operator.OR)
                .count();
        return count;
    }

    private static Node enclosingCallable(Node node) {
        Node current = node.getParentNode().orElse(null);
        while (current != null) {
            if (current instanceof CallableDeclaration<?> || current instanceof CompactConstructorDeclaration) {
                return current;
            }
            current = current.getParentNode().orElse(null);
        }
        return null;
    }

    private static int owned(Node callable, Class<? extends Node> type) {
        return (int) callable.findAll(type).stream()
                .filter(node -> enclosingCallable(node) == callable)
                .count();
    }
}
