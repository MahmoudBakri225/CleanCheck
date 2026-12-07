package com.cleancheck.rules;

import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.cleancheck.analysis.JavaAst;
import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class NameConventionRule implements Rule {

    @Override
    public String getName() {
        return "Naming Convention";
    }

    @Override
    public List<Warning> analyze(String fileName, String source) {
        List<Warning> warnings = new ArrayList<>();

        JavaAst.parse(source).ifPresent(cu -> {
            for (TypeDeclaration<?> type : cu.findAll(TypeDeclaration.class)) {
                String name = type.getNameAsString();
                if (!name.isEmpty() && !Character.isUpperCase(name.charAt(0))) {
                    warnings.add(warn(fileName, JavaAst.line(type),
                            "Type name '" + name + "' should start with uppercase.",
                            "Use PascalCase for class/interface names."));
                }
            }

            for (MethodDeclaration method : cu.findAll(MethodDeclaration.class)) {
                String name = method.getNameAsString();
                if (!name.isEmpty() && Character.isUpperCase(name.charAt(0))) {
                    warnings.add(warn(fileName, JavaAst.line(method),
                            "Method '" + name + "' should start with lowercase.",
                            "Use camelCase for method names."));
                }
            }

            for (FieldDeclaration field : cu.findAll(FieldDeclaration.class)) {
                boolean constant = field.isStatic() && field.isFinal();
                for (VariableDeclarator variable : field.getVariables()) {
                    String name = variable.getNameAsString();
                    if ((constant && isConstantName(name)) || name.isEmpty()) {
                        continue;
                    }
                    if (Character.isUpperCase(name.charAt(0))) {
                        warnings.add(warn(fileName, JavaAst.line(variable),
                                "Field '" + name + "' should start with lowercase.",
                                "Use camelCase for fields (unless it is a constant)."));
                    }
                }
            }

            for (VariableDeclarator variable : cu.findAll(VariableDeclarator.class)) {
                if (!(variable.getParentNode().orElse(null)
                        instanceof com.github.javaparser.ast.expr.VariableDeclarationExpr)) {
                    continue;
                }
                String name = variable.getNameAsString();
                if (!name.isEmpty() && Character.isUpperCase(name.charAt(0))) {
                    warnings.add(warn(fileName, JavaAst.line(variable),
                            "Local variable '" + name + "' should start with lowercase.",
                            "Use camelCase for local variables."));
                }
            }

            for (Parameter parameter : cu.findAll(Parameter.class)) {
                String name = parameter.getNameAsString();
                if (!name.isEmpty() && Character.isUpperCase(name.charAt(0))) {
                    warnings.add(warn(fileName, JavaAst.line(parameter),
                            "Parameter '" + name + "' should start with lowercase.",
                            "Use camelCase for parameters."));
                }
            }
        });

        return warnings;
    }

    private boolean isConstantName(String name) {
        return !name.isEmpty() && name.equals(name.toUpperCase(Locale.ROOT));
    }

    private Warning warn(String file, int line, String message, String suggestion) {
        return new Warning(file, line, getName(), Severity.WARNING, message, suggestion);
    }
}
