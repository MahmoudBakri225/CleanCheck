package com.cleancheck.rules;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AssignExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.ReturnStmt;
import com.cleancheck.analysis.JavaAst;
import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Streams, readers, sockets... stored in a local variable that is never closed. */
public class UnclosedResourceRule implements Rule {

    private static final Set<String> CLOSEABLE = Set.of(
            "FileInputStream", "FileOutputStream", "FileReader", "FileWriter",
            "BufferedReader", "BufferedWriter", "InputStreamReader", "OutputStreamWriter",
            "PrintWriter", "PrintStream", "ObjectInputStream", "ObjectOutputStream",
            "RandomAccessFile", "Scanner", "Socket", "ServerSocket", "ZipFile", "JarFile");

    private static final Set<String> READS = Set.of(
            "read", "readObject", "readLine", "readAllBytes", "readAllLines", "next", "nextLine", "nextInt");

    @Override
    public String getName() {
        return "Unclosed Resource";
    }

    @Override
    public List<Warning> analyze(String fileName, String source) {
        List<Warning> warnings = new ArrayList<>();

        JavaAst.parse(source).ifPresent(cu -> {
            for (ObjectCreationExpr creation : cu.findAll(ObjectCreationExpr.class)) {
                if (!CLOSEABLE.contains(creation.getType().getNameAsString())
                        || isSystemStream(creation)
                        || isTryResource(creation)) {
                    continue;
                }
                if (isReadAndDropped(creation)) {
                    String type = creation.getType().getNameAsString();
                    warnings.add(new Warning(
                            fileName,
                            JavaAst.line(creation),
                            getName(),
                            Severity.WARNING,
                            type + " is read once and never closed.",
                            "Open it in try-with-resources: try (" + type + " resource = ...) { ... }"
                    ));
                    continue;
                }
                String variable = assignedLocal(creation);
                BlockStmt immediateBlock = JavaAst.ancestor(creation, BlockStmt.class).orElse(null);
                if (variable == null || immediateBlock == null) {
                    continue; // returned, passed on, wrapped or stored in a field: someone else owns it
                }
                // Check the enclosing callable block when declared outside a try/finally so sibling finally blocks count.
                Node searchScope = JavaAst.ancestor(creation, com.github.javaparser.ast.body.CallableDeclaration.class)
                        .map(c -> (Node) c)
                        .orElse(immediateBlock);
                boolean closed = searchScope.findAll(MethodCallExpr.class).stream()
                        .anyMatch(call -> call.getNameAsString().equals("close")
                                && call.getScope().orElse(null) instanceof NameExpr n
                                && n.getNameAsString().equals(variable));
                boolean inTryWithResourcesVar = searchScope.findAll(com.github.javaparser.ast.stmt.TryStmt.class).stream()
                        .anyMatch(t -> t.getResources().stream()
                                .anyMatch(res -> res instanceof NameExpr n && n.getNameAsString().equals(variable)));
                boolean returnedDirectly = immediateBlock.findAll(ReturnStmt.class).stream()
                        .flatMap(statement -> statement.getExpression().stream())
                        .anyMatch(expr -> expr instanceof NameExpr n && n.getNameAsString().equals(variable));
                if (returnedDirectly || inTryWithResourcesVar) {
                    continue;
                }
                if (!closed) {
                    warnings.add(new Warning(
                            fileName,
                            JavaAst.line(creation),
                            getName(),
                            Severity.WARNING,
                            "'" + variable + "' (" + creation.getType().getNameAsString() + ") is never closed.",
                            "Open it in try-with-resources: try (" + creation.getType().getNameAsString()
                                    + " " + variable + " = ...) { ... }"
                    ));
                }
            }
        });

        return warnings;
    }

    private static boolean isSystemStream(ObjectCreationExpr creation) {
        for (var arg : creation.getArguments()) {
            String text = arg.toString();
            if (text.equals("System.in") || text.equals("System.out") || text.equals("System.err")) {
                return true;
            }
            if (arg instanceof ObjectCreationExpr nested && isSystemStream(nested)) {
                return true;
            }
        }
        return false;
    }

    /** True when the creation sits inside a try-with-resources resource declaration. */
    private static boolean isTryResource(ObjectCreationExpr creation) {
        Node child = creation;
        Node parent = creation.getParentNode().orElse(null);
        while (parent != null) {
            if (parent instanceof com.github.javaparser.ast.stmt.TryStmt tryStmt
                    && tryStmt.getResources().contains(child)) {
                return true;
            }
            child = parent;
            parent = parent.getParentNode().orElse(null);
        }
        return false;
    }

    /** True for new X(...).readSomething(): nothing keeps a reference that could close it. */
    private static boolean isReadAndDropped(ObjectCreationExpr creation) {
        return creation.getParentNode().orElse(null) instanceof MethodCallExpr call
                && call.getScope().orElse(null) == creation
                && READS.contains(call.getNameAsString());
    }

    /** The local variable that directly receives the creation, or null. */
    private static String assignedLocal(ObjectCreationExpr creation) {
        Node parent = creation.getParentNode().orElse(null);
        if (parent instanceof VariableDeclarator declarator
                && declarator.getParentNode().orElse(null) instanceof com.github.javaparser.ast.expr.VariableDeclarationExpr) {
            return declarator.getNameAsString();
        }
        if (parent instanceof AssignExpr assign && assign.getTarget() instanceof NameExpr target) {
            return target.getNameAsString();
        }
        return null;
    }
}
