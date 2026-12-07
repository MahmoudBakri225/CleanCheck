package com.cleancheck.rules;

import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.cleancheck.analysis.JavaAst;
import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;

import java.util.ArrayList;
import java.util.List;

public class TooManyParametersRule implements Rule {

    private final int max;

    public TooManyParametersRule() {
        this(4);
    }

    public TooManyParametersRule(int max) {
        this.max = max;
    }

    @Override
    public String getName() {
        return "Too Many Parameters";
    }

    @Override
    public List<Warning> analyze(String fileName, String source) {
        List<Warning> warnings = new ArrayList<>();

        JavaAst.parse(source).ifPresent(cu -> {
            List<CallableDeclaration<?>> callables = new ArrayList<>();
            callables.addAll(cu.findAll(MethodDeclaration.class));
            callables.addAll(cu.findAll(ConstructorDeclaration.class));
            for (CallableDeclaration<?> callable : callables) {
                int count = callable.getParameters().size();
                if (count > max) {
                    warnings.add(new Warning(
                            fileName,
                            JavaAst.line(callable),
                            getName(),
                            Severity.WARNING,
                            "Method '" + callable.getNameAsString() + "' has " + count + " parameters.",
                            "Group related values into a small class or record."
                    ));
                }
            }
        });

        return warnings;
    }
}
