package com.cleancheck.rules;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.CompactConstructorDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.cleancheck.analysis.JavaAst;
import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;

import java.util.ArrayList;
import java.util.List;

public class LongMethodRule implements Rule {

    private final int maxLines;

    public LongMethodRule() {
        this(40);
    }

    public LongMethodRule(int maxLines) {
        this.maxLines = maxLines;
    }

    @Override
    public String getName() {
        return "Long Method";
    }

    @Override
    public List<Warning> analyze(String fileName, String source) {
        List<Warning> warnings = new ArrayList<>();

        JavaAst.parse(source).ifPresent(cu -> {
            List<CallableDeclaration<?>> methods = new ArrayList<>();
            methods.addAll(cu.findAll(MethodDeclaration.class));
            methods.addAll(cu.findAll(ConstructorDeclaration.class));
            for (CallableDeclaration<?> method : methods) {
                checkLength(fileName, method, method.getNameAsString(), warnings);
            }
            for (CompactConstructorDeclaration compact : cu.findAll(CompactConstructorDeclaration.class)) {
                checkLength(fileName, compact, compact.getNameAsString(), warnings);
            }
        });

        return warnings;
    }

    private void checkLength(String fileName, Node method, String name, List<Warning> warnings) {
        int begin = method.getBegin().map(p -> p.line).orElse(0);
        int end = method.getEnd().map(p -> p.line).orElse(begin);
        int lines = end - begin + 1;
        if (lines > maxLines) {
            warnings.add(new Warning(
                    fileName,
                    begin,
                    getName(),
                    Severity.WARNING,
                    "Method '" + name + "' is too long (" + lines + " lines).",
                    "Split it into smaller methods with clear names (limit: " + maxLines + " lines)."
            ));
        }
    }
}
