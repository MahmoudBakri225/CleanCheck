package com.cleancheck.ui.automation;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.function.Function;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Tests each report export format as its own JUnit result in the IDE. */
@ExtendWith(JavaFxRuntimeExtension.class)
class ReportExportAutomationTest extends GuiAutomationSupport {

    private Path reportTarget;

    @BeforeEach
    void prepareReportProject() throws Exception {
        // Purpose: gives each report case a clean project and a deterministic replacement for the save dialog.
        Path project = Files.createDirectories(temporaryDirectory.resolve("report-project"));
        Files.writeString(project.resolve("Sample.java"), "class Sample { int value = 1; }\n");
        launchGui(project);
        reportTarget = temporaryDirectory.resolve("CleanCheck-Test-Report");
        Function<Stage, File> picker = ignored -> reportTarget.toFile();
        setPrivateField(application, "reportTargetPicker", picker);
    }

    @Test
    @DisplayName("Report - export an HTML report")
    void exportsHtmlReport() throws Exception {
        // Purpose: verifies the manually confirmed Report action writes a usable HTML report file.
        exportAndAssert(".html", contents -> contents.toLowerCase().contains("<html"));
    }

    @Test
    @DisplayName("Report - export a JSON report")
    void exportsJsonReport() throws Exception {
        // Purpose: verifies the supported JSON report action creates a JSON document.
        exportAndAssert(".json", contents -> contents.stripLeading().startsWith("{"));
    }

    @Test
    @DisplayName("Report - export a CSV report")
    void exportsCsvReport() throws Exception {
        // Purpose: verifies the supported CSV report action writes a file with its expected column header.
        exportAndAssert(".csv", contents -> contents.contains("File") || contents.contains("file"));
    }

    @Test
    @DisplayName("Report - export a SARIF report")
    void exportsSarifReport() throws Exception {
        // Purpose: verifies the supported SARIF report action writes a SARIF document.
        exportAndAssert(".sarif", contents -> contents.toLowerCase().contains("sarif"));
    }

    private void exportAndAssert(String extension, java.util.function.Predicate<String> contentCheck)
            throws Exception {
        reportTarget = reportTarget.resolveSibling(reportTarget.getFileName() + extension);
        Function<Stage, File> picker = ignored -> reportTarget.toFile();
        setPrivateField(application, "reportTargetPicker", picker);
        clickButton("Report");
        waitForLabelText("Report exported:", Duration.ofSeconds(45));
        assertTrue(Files.isRegularFile(reportTarget) && Files.size(reportTarget) > 0,
                "The Report action should create " + reportTarget.getFileName());
        assertTrue(contentCheck.test(Files.readString(reportTarget)),
                "The exported file should contain a valid-looking " + extension + " report.");
    }
}
