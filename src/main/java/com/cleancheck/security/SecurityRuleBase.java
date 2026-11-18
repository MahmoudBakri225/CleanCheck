package com.cleancheck.security;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.cleancheck.analysis.JavaAst;
import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;
import com.cleancheck.rules.Rule;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared base for preliminary security rules. Each rule scans one file's AST and reports leads, not proof.
 */
abstract class SecurityRuleBase implements Rule {

    private final String name;

    SecurityRuleBase(String name) {
        this.name = name;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public List<Warning> analyze(String fileName, String source) {
        List<Warning> found = new ArrayList<>();
        JavaAst.parse(source).ifPresent(cu -> scan(cu, fileName, found));
        return found;
    }

    abstract void scan(CompilationUnit cu, String fileName, List<Warning> out);

    final void add(List<Warning> out, String fileName, Node at, Severity severity, String message, String fix) {
        String cwe = SecurityCatalog.info(name).map(SecurityCatalog.Info::cwe).orElse("CWE");
        out.add(new Warning(fileName, JavaAst.line(at), name, severity, "[" + cwe + "] " + message, fix));
    }

    final void add(List<Warning> out, String fileName, Node at, Severity severity, String message) {
        String cwe = SecurityCatalog.info(name).map(SecurityCatalog.Info::cwe).orElse("CWE");
        String fix = SecurityCatalog.info(name).map(SecurityCatalog.Info::fix).orElse("");
        out.add(new Warning(fileName, JavaAst.line(at), name, severity, "[" + cwe + "] " + message, fix));
    }
}
