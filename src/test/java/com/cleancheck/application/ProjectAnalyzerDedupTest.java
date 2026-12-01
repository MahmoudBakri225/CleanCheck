package com.cleancheck.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;
import com.cleancheck.quality.QualityScore;
import com.cleancheck.report.ReportWriter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectAnalyzerDedupTest {

    private static Warning w(int line, String rule, Severity severity) {
        return new Warning("A.java", line, rule, severity, "msg", "fix");
    }

    @Test
    void identicalFindingsAreCountedOnce() {
        List<Warning> in = List.of(
                w(49, "String Comparison", Severity.CRITICAL),
                w(49, "String Comparison", Severity.CRITICAL),
                w(20, "SQL Injection", Severity.CRITICAL));
        List<Warning> out = ProjectAnalyzer.deduplicate(in);
        assertEquals(2, out.size());
        assertEquals(2, new QualityScore().countCritical(out));
        assertEquals(49, out.get(0).getLineNumber(), "first occurrence and order are kept");
    }

    @Test
    void differentLinesOrRulesAreKept() {
        List<Warning> in = List.of(
                w(10, "Encapsulation", Severity.WARNING),
                w(11, "Encapsulation", Severity.WARNING),
                w(10, "Magic Number", Severity.INFO));
        assertEquals(3, ProjectAnalyzer.deduplicate(in).size());
    }

    @Test
    void analyzerResultHasNoDuplicatesAndPdfIsWritten(@TempDir Path dir) throws Exception {
        Path src = dir.resolve("src/main/java");
        Files.createDirectories(src);
        Files.writeString(src.resolve("Demo.java"),
                "public class Demo {\n"
                + "    boolean f(String a, String b) {\n"
                + "        return a == \"x\" || b == \"y\";\n"
                + "    }\n"
                + "}\n");
        AnalysisResult result = new ProjectAnalyzer().analyze(dir);
        long unique = result.warnings().stream()
                .map(x -> x.getFileName() + x.getLineNumber() + x.getRuleName() + x.getSeverity() + x.getMessage())
                .distinct().count();
        assertEquals(unique, result.warnings().size());

        Path pdf = dir.resolve("out.pdf");
        ReportWriter.write(result, pdf);
        byte[] head = Files.readAllBytes(pdf);
        assertTrue(head.length > 5 && new String(head, 0, 5, java.nio.charset.StandardCharsets.ISO_8859_1).equals("%PDF-"));
    }
}
