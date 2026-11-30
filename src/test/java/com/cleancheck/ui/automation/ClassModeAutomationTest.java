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

/** Splits the mentor's Class Mode workflow into visible selection, analysis, and export cases. */
@ExtendWith(JavaFxRuntimeExtension.class)
class ClassModeAutomationTest extends GuiAutomationSupport {

    private Path classFolder;

    @BeforeEach
    void prepareStudentFolder() throws Exception {
        // Purpose: creates one disposable student project and replaces the native folder picker for automation.
        classFolder = Files.createDirectories(temporaryDirectory.resolve("class-folder"));
        Path student = Files.createDirectories(classFolder.resolve("StudentOne"));
        Files.writeString(student.resolve("Sample.java"),
                "class Sample { String role = \"admin\"; }\n");
        launchGui(classFolder);
        Object controller = getPrivateField(application, "classMode");
        Function<Stage, File> picker = ignored -> classFolder.toFile();
        setPrivateField(controller, "classFolderPicker", picker);
        clickButton("Class Mode");
    }

    @Test
    @DisplayName("Class Mode - choose and display a class folder")
    void chooseClassFolder() throws Exception {
        // Purpose: reproduces selecting a parent folder and checking that the chosen path is displayed.
        clickButton("Choose Class Folder");
        assertTrue(hasVisibleText(classFolder.toString()), "The selected class folder should be shown.");
    }

    @Test
    @DisplayName("Class Mode - analyze and rank the student project")
    void analyzeClassAndShowStudent() throws Exception {
        // Purpose: verifies the class analysis completes and lists the student project in its results.
        analyzeClass();
        assertTrue(hasVisibleText("StudentOne"), "The student project should appear in the ranking/results.");
    }

    @Test
    @DisplayName("Class Mode - export the class report")
    void exportClassReport() throws Exception {
        // Purpose: checks the mentor can export the analyzed class results to the expected HTML report.
        analyzeClass();
        clickButton("Export HTML Report");
        Path report = classFolder.resolve("reports/CleanCheck_Class_Report.html");
        assertTrue(Files.isRegularFile(report), "Class Mode should write its HTML report.");
        assertTrue(Files.readString(report).contains("StudentOne"),
                "The class report should include the student.");
    }

    private void analyzeClass() throws Exception {
        clickButton("Choose Class Folder");
        clickButton("Analyze Class");
        waitForLabelText("Class analysis completed", Duration.ofSeconds(30));
    }
}
