package com.cleancheck.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** End-to-end UI smoke test: navigate, scan a fixture, and inspect the resulting screens. */
class CleanCheckGuiAutomationTest {

    @TempDir
    Path temporaryDirectory;

    private Stage stage;
    private CleanCheckGUI application;
    private String originalDatabasePath;

    @BeforeAll
    static void startJavaFxToolkit() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyStarted) {
            started.countDown();
        }
        assertTrue(started.await(15, TimeUnit.SECONDS), "JavaFX toolkit did not start");
        onFx(() -> {
            Platform.setImplicitExit(false);
            return null;
        });
    }

    @AfterAll
    static void stopJavaFxToolkit() {
        Platform.exit();
    }

    @AfterEach
    void closeWindowAndRestoreProperties() throws Exception {
        if (stage != null) {
            onFx(() -> {
                stage.close();
                return null;
            });
        }
        restoreProperty("cleancheck.database.path", originalDatabasePath);
    }

    @Test
    void scansFixtureThroughAnalyzeAndShowsIssuesAndDashboard() throws Exception {
        Path project = Files.createDirectories(temporaryDirectory.resolve("fixture-project"));
        Path source = project.resolve("Sample.java");
        String originalSource = """
                public class Sample {
                    public boolean same(String left, String right) {
                        return left == "admin";
                    }
                }
                """;
        Files.writeString(source, originalSource);

        launchGui(project);

        clickButton("Analyze");
        assertTrue(hasLabelMatching(text -> text.startsWith("READ-ONLY SCAN")),
                "Analyze screen should explain that scans are read-only");

        clickButton("Start Analysis");
        waitForLabelText("Analysis completed", Duration.ofSeconds(45));
        assertEquals(originalSource, Files.readString(source), "A scan must not modify project files");

        clickButton("Dashboard");
        assertTrue(hasLabelMatching(text -> text.matches("Score \\d+ / 100")),
                "Dashboard should show the calculated quality score");
        assertTrue(hasLabelMatching(text -> text.contains("findings can be fixed automatically")),
                "Dashboard should show the auto-fixable issue summary");

        clickButton("Issues");
        assertTrue(hasIssueInVisibleTable("String Comparison"),
                "Issues screen should show the string-reference comparison finding");
    }

    @Test
    void appliesAndRollsBackSafeFixesThroughIssuesScreen() throws Exception {
        Path project = Files.createDirectories(temporaryDirectory.resolve("fix-rollback-project"));
        Path source = project.resolve("Sample.java");
        String originalSource = "public class Sample {\n"
                + "    public boolean sameA(String role) { return role == \"admin\"; }\n"
                + "    public boolean sameB(String role) { return role == \"user\"; }\n"
                + "}\n";
        Files.writeString(source, originalSource);
        assertTrue(new com.cleancheck.fix.FixEngine().canFix(source, "String Comparison", 2),
                "Fixture must exercise a supported String Comparison fix");
        launchGui(project);

        clickButton("Analyze");
        clickButton("Start Analysis");
        waitForLabelText("Analysis completed", Duration.ofSeconds(45));
        clickButton("Issues");

        selectIssueByRule("String Comparison");
        waitForButtonEnabled("Apply safe fix", Duration.ofSeconds(10));
        clickButtonAndAcceptConfirmation("Apply safe fix");
        waitForSourceChange(source, originalSource, Duration.ofSeconds(45));
        waitForLabelText("Analysis completed", Duration.ofSeconds(45));
        assertEquals(1, occurrences(Files.readString(source), "=="));

        selectIssueByRule("String Comparison");
        waitForButtonEnabled("Apply safe fix", Duration.ofSeconds(10));
        clickButtonAndAcceptConfirmation("Apply safe fix");
        waitForSourceChange(source, Files.readString(source), Duration.ofSeconds(45));
        waitForLabelText("Analysis completed", Duration.ofSeconds(45));

        clickButton("Rollback Last Fix");
        waitForSourceContains(source, "==", 1, Duration.ofSeconds(45));
        waitForLabelText("Analysis completed", Duration.ofSeconds(45));
        clickButton("Rollback Last Fix");
        waitForSourceEquals(source, originalSource, Duration.ofSeconds(45));
        waitForLabelText("Analysis completed", Duration.ofSeconds(45));
    }
    private void launchGui(Path project) throws Exception {
        originalDatabasePath = System.getProperty("cleancheck.database.path");
        System.setProperty("cleancheck.database.path", temporaryDirectory.resolve("db/automation.db").toString());
        stage = onFx(() -> {
            CleanCheckGUI app = new CleanCheckGUI(
                    new RecentProjects(temporaryDirectory.resolve("recent-projects.txt")));
            application = app;
            Field projectPath = CleanCheckGUI.class.getDeclaredField("projectPath");
            projectPath.setAccessible(true);
            projectPath.set(app, project);

            Stage testStage = new Stage();
            app.start(testStage);
            testStage.getScene().getRoot().applyCss();
            testStage.getScene().getRoot().layout();
            return testStage;
        });
    }

    private void clickButton(String text) throws Exception {
        onFx(() -> {
            Button button = findButton(stage.getScene(), text);
            assertNotNull(button, "Could not find button: " + text);
            assertFalse(button.isDisabled(), "Button is disabled: " + text);
            button.fire();
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            return null;
        });
    }

    private boolean buttonEnabled(String text) throws Exception {
        return onFx(() -> {
            Button button = findButton(stage.getScene(), text);
            return button != null && !button.isDisabled();
        });
    }

    private void clickButtonAndAcceptConfirmation(String text) throws Exception {
        onFx(() -> {
            Button button = findButton(stage.getScene(), text);
            assertNotNull(button, "Could not find button: " + text);
            assertFalse(button.isDisabled(), "Button is disabled: " + text);

            java.util.concurrent.atomic.AtomicInteger attempts = new java.util.concurrent.atomic.AtomicInteger();
            Runnable acceptDialog = new Runnable() {
                @Override
                public void run() {
                    for (Window window : Window.getWindows()) {
                        if (window.isShowing() && window != stage && window.getScene() != null) {
                            Button ok = findButton(window.getScene(), "OK");
                            if (ok != null) {
                                ok.fire();
                                return;
                            }
                        }
                    }
                    if (attempts.incrementAndGet() < 50) {
                        Platform.runLater(this);
                    }
                }
            };
            Platform.runLater(acceptDialog);
            button.fire();
            return null;
        });
    }

    private void selectIssueWithAutomaticFix() throws Exception {
        onFx(() -> {
            for (Node node : stage.getScene().getRoot().lookupAll(".list-view")) {
                if (node instanceof ListView<?> list) {
                    for (int i = 0; i < list.getItems().size(); i++) {
                        Object item = list.getItems().get(i);
                        if (item instanceof IssueRow issue && issue.isAutoFixable()) {
                            list.getSelectionModel().select(i);
                            return null;
                        }
                    }
                }
            }
            fail("Issues screen has no auto-fixable finding to select");
            return null;
        });
    }

    private void selectIssueByRule(String rule) throws Exception {
        onFx(() -> {
            for (Node node : stage.getScene().getRoot().lookupAll(".list-view")) {
                if (node instanceof ListView<?> list) {
                    for (int i = 0; i < list.getItems().size(); i++) {
                        Object item = list.getItems().get(i);
                        if (item instanceof IssueRow issue && rule.equals(issue.getRule())
                                && "Open".equalsIgnoreCase(issue.getStatus())) {
                            list.getSelectionModel().select(i);
                            return null;
                        }
                    }
                }
            }
            fail("Could not find an open issue for rule: " + rule);
            return null;
        });
    }

    private void waitForButtonEnabled(String text, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (buttonEnabled(text)) return;
            Thread.sleep(100);
        }
        String diagnostic = onFx(() -> {
            Button b = findButton(stage.getScene(), text);
            StringBuilder d = new StringBuilder("btn=").append(b == null ? "missing" : b.getText()+" disabled="+b.isDisabled());
            for (Node n : stage.getScene().getRoot().lookupAll(".list-view")) if (n instanceof ListView<?> l) for (Object x : l.getItems()) if (x instanceof IssueRow i) d.append(" [").append(i.getRule()).append(" line=").append(i.getLine()).append(" status=").append(i.getStatus()).append(" auto=").append(i.isAutoFixable()).append("]");
            for (String name : new String[]{"analysisRunning", "fixRunning"}) { Field f=CleanCheckGUI.class.getDeclaredField(name); f.setAccessible(true); d.append(" ").append(name).append("=").append(f.getBoolean(application)); }
            return d.toString();
        });
        fail("Timed out waiting for button to enable: " + text + "; " + diagnostic);
    }

    private void waitForSourceChange(Path source, String oldText, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            String current = Files.readString(source);
            if (!current.equals(oldText)) return;
            Thread.sleep(100);
        }
        fail("Timed out waiting for Auto Fix to modify the fixture");
    }

    private void waitForSourceContains(Path source, String token, int expected, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (occurrences(Files.readString(source), token) == expected) return;
            Thread.sleep(100);
        }
        fail("Timed out waiting for rollback to restore source state");
    }

    private void waitForSourceEquals(Path source, String expected, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (expected.equals(Files.readString(source))) return;
            Thread.sleep(100);
        }
        fail("Timed out waiting for rollback to restore original source");
    }
    private static int occurrences(String text, String fragment) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(fragment, index)) >= 0) {
            count++;
            index += fragment.length();
        }
        return count;
    }

    private boolean hasLabelMatching(java.util.function.Predicate<String> predicate) throws Exception {
        return onFx(() -> labels(stage.getScene()).stream()
                .map(Label::getText)
                .filter(java.util.Objects::nonNull)
                .anyMatch(predicate));
    }

    private void waitForLabelText(String expectedPart, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (hasLabelMatching(text -> text.contains(expectedPart))) {
                return;
            }
            Thread.sleep(100);
        }
        fail("Timed out waiting for UI text: " + expectedPart);
    }

    private boolean hasIssueInVisibleTable(String rule) throws Exception {
        return onFx(() -> {
            for (Node node : stage.getScene().getRoot().lookupAll(".list-view")) {
                if (node instanceof ListView<?> list) {
                    for (Object item : list.getItems()) {
                        if (item instanceof IssueRow issue && rule.equals(issue.getRule())) {
                            return true;
                        }
                    }
                }
            }
            return false;
        });
    }

    private static Button findButton(Scene scene, String text) {
        for (Node node : scene.getRoot().lookupAll(".button")) {
            if (node instanceof Button button && button.getText() != null && button.getText().contains(text)) {
                return button;
            }
        }
        return null;
    }

    private static java.util.List<Label> labels(Scene scene) {
        return scene.getRoot().lookupAll(".label").stream()
                .filter(Label.class::isInstance)
                .map(Label.class::cast)
                .toList();
    }

    private static <T> T onFx(Callable<T> action) throws Exception {
        if (Platform.isFxApplicationThread()) {
            return action.call();
        }
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(20, TimeUnit.SECONDS);
    }

    private static void restoreProperty(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, value);
        }
    }
}
