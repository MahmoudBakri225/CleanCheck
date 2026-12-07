package com.cleancheck.report;

import com.cleancheck.application.AnalysisResult;
import com.cleancheck.application.ProjectAnalyzer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdfReportExporterTest {

    @TempDir
    Path directory;

    @Test
    // Purpose: checks that the exporter writes a real PDF file (starts with the %PDF header), not HTML.
    void writesRealPdfFile() throws Exception {
        Files.writeString(directory.resolve("Example.java"), "class Example { }\n");
        AnalysisResult result = new ProjectAnalyzer().analyze(directory);

        Path pdf = PdfReportExporter.write(result, directory.resolve("out/report.pdf"));

        byte[] bytes = Files.readAllBytes(pdf);
        assertTrue(bytes.length > 500, "PDF should not be empty");
        assertEquals("%PDF-", new String(bytes, 0, 5, StandardCharsets.US_ASCII));
    }

    @Test
    // Purpose: ensures PdfReportExporter refuses to overwrite an analyzed Java source file.
    void refusesToOverwriteAnalyzedSource() throws Exception {
        Path source = directory.resolve("Example.java");
        Files.writeString(source, "class Example { }\n");
        AnalysisResult result = new ProjectAnalyzer().analyze(directory);

        assertThrows(java.io.IOException.class, () -> PdfReportExporter.write(result, source));
    }
}