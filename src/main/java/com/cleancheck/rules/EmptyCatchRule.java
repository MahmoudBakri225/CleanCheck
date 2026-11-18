package com.cleancheck.rules;

import com.github.javaparser.ast.stmt.CatchClause;
import com.cleancheck.analysis.JavaAst;
import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;

import java.util.ArrayList;
import java.util.List;

public class EmptyCatchRule implements Rule {

    @Override
    public String getName() {
        return "Empty Catch";
    }

    @Override
    public List<Warning> analyze(String fileName, String source) {
        List<Warning> warnings = new ArrayList<>();

        JavaAst.parse(source).ifPresent(cu -> {
            for (CatchClause catchClause : cu.findAll(CatchClause.class)) {
                if (catchClause.getBody().getStatements().isEmpty()) {
                    // A comment inside the block means the author decided to ignore the error on purpose.
                    boolean explained = !catchClause.getBody().getAllContainedComments().isEmpty();
                    warnings.add(new Warning(
                            fileName,
                            JavaAst.line(catchClause),
                            getName(),
                            explained ? Severity.INFO : Severity.CRITICAL,
                            explained
                                    ? "Empty catch block with a comment: the exception is ignored on purpose."
                                    : "Empty catch block swallows the exception.",
                            explained
                                    ? "Fine if intended. Consider logging at debug level so the failure is not invisible."
                                    : "Log the error, rethrow it, or handle it properly."
                    ));
                }
            }
        });

        return warnings;
    }
}
