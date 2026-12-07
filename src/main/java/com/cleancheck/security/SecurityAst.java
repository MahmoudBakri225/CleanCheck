package com.cleancheck.security;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.CompactConstructorDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.InitializerDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.ArrayAccessExpr;
import com.github.javaparser.ast.expr.AssignExpr;
import com.github.javaparser.ast.expr.BinaryExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.cleancheck.analysis.JavaAst;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * AST helpers for security rules, including a simple taint check.
 * Flow tracks user input inside a method and also class fields that were
 * assigned from sources in the same class (same-class inter-method leakage).
 */
final class SecurityAst {

    private static final Set<String> SOURCES = Set.of(
            "nextLine", "nextInt", "readLine", "getParameter",
            "getHeader", "getQueryString", "getInputStream", "readAllBytes", "readString"
    );

    private SecurityAst() {
    }

    static int line(Node node) {
        return JavaAst.line(node);
    }

    /** Method, constructor, or initializer that contains the node. */
    static Node callableOf(Node node) {
        Node current = node;
        while (current != null) {
            if (current instanceof MethodDeclaration
                    || current instanceof ConstructorDeclaration
                    || current instanceof CompactConstructorDeclaration
                    || current instanceof InitializerDeclaration) {
                return current;
            }
            current = current.getParentNode().orElse(null);
        }
        return node;
    }

    /** Enclosing type declaration for same-class field taint. */
    static Optional<TypeDeclaration<?>> classOf(Node node) {
        Node current = node;
        while (current != null) {
            if (current instanceof TypeDeclaration<?> t) {
                return Optional.of(t);
            }
            current = current.getParentNode().orElse(null);
        }
        return Optional.empty();
    }

    static boolean isDynamic(Expression expression) {
        return !expression.isStringLiteralExpr()
                && !expression.isTextBlockLiteralExpr()
                && !expression.isIntegerLiteralExpr()
                && !expression.isBooleanLiteralExpr()
                && !expression.isNullLiteralExpr()
                && !expression.isCharLiteralExpr()
                && !expression.isDoubleLiteralExpr()
                && !expression.isLongLiteralExpr();
    }

    /** True when the expression is assembled dynamically (concatenation / format), not a plain literal. */
    /** True when {@code name} is an UPPER_CASE static final field declared in the same file. */
    private static boolean isConstantField(Node context, String name) {
        if (!name.matches("[A-Z][A-Z0-9_]*")) {
            return false;
        }
        return context.findCompilationUnit()
                .map(unit -> unit.findAll(com.github.javaparser.ast.body.FieldDeclaration.class).stream()
                        .anyMatch(field -> field.isStatic() && field.isFinal()
                                && field.getVariables().stream().anyMatch(v -> v.getNameAsString().equals(name))))
                .orElse(false);
    }

    static boolean isBuiltDynamically(Expression expression, Node context) {
        return built(expression, context, 0);
    }

    static boolean built(Expression e, Node context, int depth) {
        if (depth > 64) {
            return false;
        }
        if (e.isStringLiteralExpr() || e.isTextBlockLiteralExpr() || e.isNullLiteralExpr()) {
            return false;
        }
        if (e.isBinaryExpr()) {
            BinaryExpr binary = e.asBinaryExpr();
            if (binary.getOperator() == BinaryExpr.Operator.PLUS) {
                return built(binary.getLeft(), context, depth + 1)
                        || built(binary.getRight(), context, depth + 1);
            }
        }
        if (e.isMethodCallExpr()) {
            MethodCallExpr call = e.asMethodCallExpr();
            String name = call.getNameAsString();
            if (name.equals("format") || name.equals("formatted")) {
                return call.getArguments().stream().anyMatch(SecurityAst::isDynamic);
            }
            if (name.equals("toString") && call.getScope().isPresent()) {
                return dynamicBuilder(call.getScope().get(), context, depth + 1);
            }
            if (name.equals("append")) {
                return call.getArguments().stream().anyMatch(SecurityAst::isDynamic)
                        || call.getScope().map(scope -> dynamicBuilder(scope, context, depth + 1)).orElse(false);
            }
            return depth > 0 || SOURCES.contains(name);
        }
        if (e.isArrayAccessExpr()) {
            return true;
        }
        if (e.isFieldAccessExpr()) {
            return !isConstantField(context, e.asFieldAccessExpr().getNameAsString());
        }
        if (e.isNameExpr()) {
            // A variable/parameter inside string building is always dynamic
            // (e.g. "SELECT ... '" + name + "'"). Without this, SQL/command injection
            // on method parameters is missed.
            if (depth > 0) {
                // ...except a constant (static final field such as SCHEMA_VERSION): it is fixed at compile time.
                return !isConstantField(context, e.asNameExpr().getNameAsString());
            }
            return isBuiltVariable(e.asNameExpr().getNameAsString(), context, depth);
        }
        return false;
    }

    private static boolean isBuiltVariable(String variable, Node context, int depth) {
        Node scope = callableOf(context);
        // Parameters of non-private methods are untrusted input for injection rules. A private helper only
        // receives what its own class passes in, so a pass-through like prepareStatement(sql) is not a finding.
        if (scope instanceof MethodDeclaration method && !method.isPrivate()) {
            for (com.github.javaparser.ast.body.Parameter parameter : method.getParameters()) {
                if (parameter.getNameAsString().equals(variable)) {
                    return true;
                }
            }
        }
        for (VariableDeclarator declarator : scope.findAll(VariableDeclarator.class)) {
            if (declarator.getNameAsString().equals(variable)
                    && declarator.getInitializer().isPresent()
                    && built(declarator.getInitializer().get(), context, depth + 1)) {
                return true;
            }
        }
        for (AssignExpr assign : scope.findAll(AssignExpr.class)) {
            if (assign.getTarget().isNameExpr()
                    && assign.getTarget().asNameExpr().getNameAsString().equals(variable)
                    && assign.getOperator() == AssignExpr.Operator.ASSIGN
                    && built(assign.getValue(), context, depth + 1)) {
                return true;
            }
        }
        return fieldHasBuiltInitializer(variable, context, depth);
    }

    private static boolean fieldHasBuiltInitializer(String variable, Node context, int depth) {
        Optional<TypeDeclaration<?>> type = classOf(context);
        if (type.isEmpty()) {
            return false;
        }
        for (FieldDeclaration field : type.get().findAll(FieldDeclaration.class)) {
            for (VariableDeclarator declarator : field.getVariables()) {
                if (declarator.getNameAsString().equals(variable)
                        && declarator.getInitializer().isPresent()
                        && built(declarator.getInitializer().get(), context, depth + 1)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Follows a StringBuilder/StringBuffer expression and appends in the current callable only. */
    private static boolean dynamicBuilder(Expression builder, Node context, int depth) {
        if (depth > 6) {
            return false;
        }
        if (builder.isObjectCreationExpr()) {
            ObjectCreationExpr creation = builder.asObjectCreationExpr();
            String type = creation.getType().getNameAsString();
            return (type.equals("StringBuilder") || type.equals("StringBuffer"))
                    && creation.getArguments().stream().anyMatch(SecurityAst::isDynamic);
        }
        if (builder.isMethodCallExpr()) {
            MethodCallExpr call = builder.asMethodCallExpr();
            if (call.getNameAsString().equals("append")) {
                return call.getArguments().stream().anyMatch(SecurityAst::isDynamic)
                        || call.getScope().map(scope -> dynamicBuilder(scope, context, depth + 1)).orElse(false);
            }
            return false;
        }
        if (!builder.isNameExpr()) {
            return false;
        }

        String name = builder.asNameExpr().getNameAsString();
        Node callable = callableOf(context);
        boolean isBuilder = callable.findAll(VariableDeclarator.class).stream()
                .filter(variable -> variable.getNameAsString().equals(name))
                .anyMatch(variable -> {
                    String type = variable.getType().asString();
                    return type.equals("StringBuilder") || type.equals("StringBuffer");
                });
        if (!isBuilder) {
            return false;
        }
        for (MethodCallExpr append : callable.findAll(MethodCallExpr.class)) {
            if (append.getNameAsString().equals("append")
                    && append.getScope().filter(Expression::isNameExpr).map(Expression::asNameExpr)
                            .map(scope -> scope.getNameAsString().equals(name)).orElse(false)
                    && append.getArguments().stream().anyMatch(SecurityAst::isDynamic)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Variables holding user input in one method, plus class fields tainted by
     * sources anywhere in the same class.
     */
    static final class Flow {

        private final Map<String, String> fieldTaint = new HashMap<>();
        private final Map<String, String> localTaint = new HashMap<>();
        private final Set<String> fieldNames = new HashSet<>();
        private final Set<String> taintedReturns = new HashSet<>();

        Flow(Node scope) {
            Optional<TypeDeclaration<?>> type = classOf(scope);
            type.ifPresent(this::collectClassFieldTaint);
            collectFromScope(scope, localTaint);
            // Learn tainted returns before collecting assignments that call these methods.
            if (type.isPresent()) {
                collectTaintedReturns(type.get());
                collectFromScope(scope, localTaint);
            }
        }

        private void collectClassFieldTaint(TypeDeclaration<?> clazz) {
            for (FieldDeclaration field : clazz.findAll(FieldDeclaration.class)) {
                for (VariableDeclarator declarator : field.getVariables()) {
                    fieldNames.add(declarator.getNameAsString());
                }
            }
            for (int pass = 0; pass < 2; pass++) {
                collectFieldInitializerTaint(clazz);
                for (MethodDeclaration method : clazz.findAll(MethodDeclaration.class)) {
                    propagateFieldTaint(method);
                }
                for (ConstructorDeclaration ctor : clazz.findAll(ConstructorDeclaration.class)) {
                    propagateFieldTaint(ctor);
                }
                for (CompactConstructorDeclaration compact : clazz.findAll(CompactConstructorDeclaration.class)) {
                    propagateFieldTaint(compact);
                }
            }
        }

        private void collectFieldInitializerTaint(TypeDeclaration<?> clazz) {
            for (FieldDeclaration field : clazz.findAll(FieldDeclaration.class)) {
                for (VariableDeclarator declarator : field.getVariables()) {
                    if (declarator.getInitializer().isPresent()) {
                        sourceIn(declarator.getInitializer().get(), Map.of())
                                .ifPresent(origin -> fieldTaint.putIfAbsent(declarator.getNameAsString(), origin));
                    }
                }
            }
        }

        private void collectTaintedReturns(TypeDeclaration<?> clazz) {
            List<MethodDeclaration> methods = clazz.findAll(MethodDeclaration.class);
            boolean changed;
            int passes = 0;
            do {
                changed = false;
                for (MethodDeclaration method : methods) {
                    if (markTaintedReturnIfFound(method)) {
                        changed = true;
                    }
                }
            } while (changed && ++passes <= methods.size());
        }

        private boolean markTaintedReturnIfFound(MethodDeclaration method) {
            if (method.getBody().isEmpty()) {
                return false;
            }
            Map<String, String> methodLocals = new HashMap<>();
            collectFromScope(method, methodLocals);
            boolean added = false;
            for (com.github.javaparser.ast.stmt.ReturnStmt ret
                    : method.getBody().get().findAll(com.github.javaparser.ast.stmt.ReturnStmt.class)) {
                if (ret.getExpression().isPresent()
                        && sourceIn(ret.getExpression().get(), methodLocals).isPresent()) {
                    added |= taintedReturns.add(method.getNameAsString());
                }
            }
            return added;
        }

        private void propagateFieldTaint(Node callable) {
            Map<String, String> tempLocals = new HashMap<>();
            collectFromScope(callable, tempLocals);
            for (AssignExpr assign : callable.findAll(AssignExpr.class)) {
                String targetName = assign.getTarget().isNameExpr()
                        ? assign.getTarget().asNameExpr().getNameAsString()
                        : (assign.getTarget().isFieldAccessExpr()
                                ? assign.getTarget().asFieldAccessExpr().getNameAsString() : null);
                if (targetName != null && fieldNames.contains(targetName) && !tempLocals.containsKey(targetName)) {
                    sourceIn(assign.getValue(), tempLocals)
                            .ifPresent(origin -> fieldTaint.putIfAbsent(targetName, origin));
                }
            }
        }

        private void collectFromScope(Node scope, Map<String, String> locals) {
            // Formal parameters of non-private methods are treated as untrusted (SQL / command injection demos).
            if (scope instanceof MethodDeclaration method && !method.isPrivate()) {
                for (com.github.javaparser.ast.body.Parameter parameter : method.getParameters()) {
                    String pname = parameter.getNameAsString();
                    if (!pname.equals("this") && !parameter.getType().isPrimitiveType()) {
                        locals.putIfAbsent(pname, "parameter '" + pname + "'");
                    }
                }
            }
            for (int pass = 0; pass < 3; pass++) {
                for (VariableDeclarator declarator : scope.findAll(VariableDeclarator.class)) {
                    if (declarator.getInitializer().isPresent()) {
                        Optional<String> origin = sourceIn(declarator.getInitializer().get(), locals);
                        if (origin.isPresent()) {
                            locals.putIfAbsent(declarator.getNameAsString(), origin.get());
                        }
                    }
                }
                for (AssignExpr assign : scope.findAll(AssignExpr.class)) {
                    if (assign.getTarget().isNameExpr()) {
                        Optional<String> origin = sourceIn(assign.getValue(), locals);
                        if (origin.isPresent()) {
                            locals.putIfAbsent(assign.getTarget().asNameExpr().getNameAsString(), origin.get());
                        }
                    }
                }
            }
        }

        Optional<String> sourceIn(Expression expression) {
            return sourceIn(expression, localTaint);
        }

        private Optional<String> sourceIn(Expression expression, Map<String, String> locals) {
            for (MethodCallExpr call : expression.findAll(MethodCallExpr.class)) {
                if (isLocalFileRead(call)) {
                    continue;
                }
                if (SOURCES.contains(call.getNameAsString())
                        || (call.getNameAsString().equals("next") && isScannerNext(call))
                        || (call.getNameAsString().equals("read") && isReaderRead(call))) {
                    return Optional.of(call.getNameAsString() + "() on line " + JavaAst.line(call));
                }
                if (taintedReturns.contains(call.getNameAsString())) {
                    return Optional.of("return of " + call.getNameAsString() + "() on line " + JavaAst.line(call));
                }
            }
            for (ArrayAccessExpr access : expression.findAll(ArrayAccessExpr.class)) {
                if (access.getName().isNameExpr()
                        && access.getName().asNameExpr().getNameAsString().equals("args")) {
                    return Optional.of("a command-line argument on line " + JavaAst.line(access));
                }
            }
            for (NameExpr name : expression.findAll(NameExpr.class)) {
                String origin = locals.get(name.getNameAsString());
                if (origin == null) {
                    origin = fieldTaint.get(name.getNameAsString());
                }
                if (origin != null) {
                    return Optional.of(origin);
                }
            }
            return Optional.empty();
        }

        private static boolean isLocalFileRead(MethodCallExpr call) {
            if (!Set.of("readString", "readAllBytes").contains(call.getNameAsString())
                    || call.getScope().isEmpty()) {
                return false;
            }
            String scope = call.getScope().get().toString();
            return scope.equals("Files") || scope.endsWith(".Files");
        }

        private static boolean isScannerNext(MethodCallExpr call) {
            if (call.getScope().isEmpty()) {
                return false;
            }
            Expression scope = call.getScope().get();
            if (!scope.isNameExpr()) {
                return false;
            }
            String name = scope.asNameExpr().getNameAsString();
            Node callable = callableOf(call);
            return callable.findAll(VariableDeclarator.class).stream()
                    .anyMatch(variable -> variable.getNameAsString().equals(name)
                            && variable.getType().asString().endsWith("Scanner"));
        }

        private static boolean isReaderRead(MethodCallExpr call) {
            if (call.getScope().isEmpty() || !call.getScope().get().isNameExpr()) {
                return false;
            }
            String name = call.getScope().get().asNameExpr().getNameAsString();
            Node callable = callableOf(call);
            return callable.findAll(VariableDeclarator.class).stream()
                    .filter(variable -> variable.getNameAsString().equals(name))
                    .map(variable -> variable.getType().asString())
                    .anyMatch(type -> type.endsWith("Reader") || type.endsWith("InputStream")
                            || type.equals("ReadableByteChannel"));
        }
    }
}
