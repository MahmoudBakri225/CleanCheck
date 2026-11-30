package com.cleancheck.report;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CsvReportExporterTest {
    @Test
    // Purpose: verifies CSV cells quote commas and escape embedded double quotes.
    void quotesCommasAndEscapesEmbeddedQuotes() {
        assertEquals("\"alpha, \"\"beta\"\"\"", CsvReportExporter.cell("alpha, \"beta\""));
    }

    @Test
    // Purpose: prevents spreadsheet formula-like text from being interpreted as a formula.
    void neutralizesFormulaLikeValues() {
        assertEquals("'=1+1", CsvReportExporter.cell("=1+1"));
        assertEquals("' @SUM(A1:A2)", CsvReportExporter.cell(" @SUM(A1:A2)"));
    }

    @Test
    // Purpose: ensures ordinary text and null cells are serialized without unwanted changes.
    void leavesOrdinaryValuesUnchanged() {
        assertEquals("ordinary text", CsvReportExporter.cell("ordinary text"));
        assertEquals("", CsvReportExporter.cell(null));
    }
}
