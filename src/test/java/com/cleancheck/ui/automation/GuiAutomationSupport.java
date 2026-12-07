package com.cleancheck.ui.automation;

import static org.junit.jupiter.api.Assertions.*;

import com.cleancheck.ui.CleanCheckGUI;
import com.cleancheck.ui.IssueRow;
import com.cleancheck.ui.RecentProjects;
import java.lang.reflect.Field;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Labeled;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.Pane;
import javafx.scene.Parent;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/** Shared fixture helpers for UI tests; every test gets a throwaway project and database. */
abstract class GuiAutomationSupport {

    @TempDir
    protected Path temporaryDirectory;

    protected Stage stage;
    protected CleanCheckGUI application;
    private String originalDatabasePath;

    @BeforeEach
    void isolateDatabase() {
        originalDatabasePath = System.getProperty("cleancheck.database.path");
        System.setProperty("cleancheck.database.path",
                temporaryDirectory.resolve("database/ui-automation.db").toString());
    }

    @AfterEach
    void closeWindowAndRestoreDatabase() throws Exception {
        if (application != null) {
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (System.nanoTime() < deadline) {
                boolean busy = onFx(() -> Boolean.TRUE.equals(field(application, "analysisRunning"))
                        || Boolean.TRUE.equals(field(application, "fixRunning")));
                if (!busy) {
                    break;
                }
                Thread.sleep(50);
            }
        }
        if (stage != null) {
            onFx(() -> {
                stage.close();
                return null;
            });
        }
        if (originalDatabasePath == null) {
            System.clearProperty("cleancheck.database.path");
        } else {
            System.setProperty("cleancheck.database.path", originalDatabasePath);
        }
    }

    /** Opens the real application shell against an isolated fixture project. */
    protected void launchGui(Path project) throws Exception {
        launchGui(project, true);
    }

    /** Opens the shell with or without a project selected, for testing the visible project picker flow. */
    protected void launchGui(Path project, boolean initiallySelected) throws Exception {
        stage = onFx(() -> {
            Constructor<CleanCheckGUI> constructor = CleanCheckGUI.class
                    .getDeclaredConstructor(RecentProjects.class);
            constructor.setAccessible(true);
            application = constructor.newInstance(
                    new RecentProjects(temporaryDirectory.resolve("recent-projects.txt")));
            if (initiallySelected) {
                Field projectPath = CleanCheckGUI.class.getDeclaredField("projectPath");
                projectPath.setAccessible(true);
                projectPath.set(application, project);
            }

            Stage testStage = new Stage();
            application.start(testStage);
            testStage.getScene().getRoot().applyCss();
            testStage.getScene().getRoot().layout();
            return testStage;
        });
    }

    /** Fires the same visible button a user would click. */
    protected void clickButton(String text) throws Exception {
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

    /** Fires a sidebar navigation control and confirms the requested page became active. */
    protected void navigateTo(String pageName) throws Exception {
        onFx(() -> {
            Map<String, Button> navButtons = field(application, "navButtons");
            Map<String, Node> pages = field(application, "pages");
            Pane pageHost = field(application, "pageHost");
            Button button = navButtons.get(pageName);
            assertNotNull(button, "No sidebar button for page: " + pageName);
            button.fire();
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            assertEquals(1, pageHost.getChildren().size(), "The page host should show one page at a time.");
            assertSame(pages.get(pageName), pageHost.getChildren().get(0),
                    "The selected sidebar page should be the page shown in the workspace.");
            return null;
        });
    }

    /** Returns the visible sidebar destinations in the order presented to a user. */
    protected java.util.List<String> sidebarPageNames() throws Exception {
        return onFx(() -> {
            Map<String, Button> navButtons = field(application, "navButtons");
            return new java.util.ArrayList<>(navButtons.keySet());
        });
    }

    protected boolean hasLabelMatching(java.util.function.Predicate<String> predicate) throws Exception {
        return onFx(() -> descendants(stage.getScene().getRoot()).stream()
                .filter(Label.class::isInstance)
                .map(Label.class::cast)
                .map(Label::getText)
                .filter(java.util.Objects::nonNull)
                .anyMatch(predicate));
    }

    /** Finds expected text in the real rendered page, including text areas and buttons. */
    protected boolean hasVisibleText(String expected) throws Exception {
        return onFx(() -> descendants(stage.getScene().getRoot()).stream().anyMatch(node -> {
            if (node instanceof Labeled labeled && labeled.getText() != null
                    && labeled.getText().contains(expected)) {
                return true;
            }
            return node instanceof TextInputControl input
                    && input.getText() != null && input.getText().contains(expected);
        }));
    }

    /** Types into a JavaFX search field identified by its visible prompt. */
    protected void enterSearchText(String prompt, String value) throws Exception {
        onFx(() -> {
            TextField field = stage.getScene().getRoot().lookupAll(".text-field").stream()
                    .filter(TextField.class::isInstance)
                    .map(TextField.class::cast)
                    .filter(candidate -> prompt.equals(candidate.getPromptText()))
                    .findFirst().orElse(null);
            assertNotNull(field, "Could not find search box with prompt: " + prompt);
            field.setText(value);
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            return null;
        });
    }

    /** Waits for an asynchronous analysis or fix to publish its completion message. */
    protected void waitForLabelText(String expectedPart, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (hasLabelMatching(text -> text.contains(expectedPart))) {
                return;
            }
            Thread.sleep(100);
        }
        fail("Timed out waiting for UI text: " + expectedPart);
    }

    protected boolean hasIssueInVisibleTable(String rule) throws Exception {
        return onFx(() -> {
            for (Node node : descendants(stage.getScene().getRoot())) {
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

    /** Checks that a finding is currently actionable after accounting for its Open or Fixed status. */
    protected boolean hasOpenIssueInVisibleTable(String rule) throws Exception {
        return onFx(() -> {
            for (Node node : descendants(stage.getScene().getRoot())) {
                if (node instanceof ListView<?> list) {
                    for (Object item : list.getItems()) {
                        if (item instanceof IssueRow issue && rule.equals(issue.getRule())
                                && "Open".equalsIgnoreCase(issue.getStatus())) {
                            return true;
                        }
                    }
                }
            }
            return false;
        });
    }

    protected void selectIssueByRule(String rule) throws Exception {
        onFx(() -> {
            for (Node node : descendants(stage.getScene().getRoot())) {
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

    /** Accepts the app's explicit confirmation before its verified-fix workflow edits a fixture. */
    protected void clickButtonAndAcceptConfirmation(String text) throws Exception {
        onFx(() -> {
            Button button = findButton(stage.getScene(), text);
            assertNotNull(button, "Could not find button: " + text);
            assertFalse(button.isDisabled(), "Button is disabled: " + text);

            AtomicInteger attempts = new AtomicInteger();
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
                    if (attempts.incrementAndGet() < 100) {
                        Platform.runLater(this);
                    }
                }
            };
            Platform.runLater(acceptDialog);
            button.fire();
            return null;
        });
    }

    protected void waitForButtonEnabled(String text, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            boolean enabled = onFx(() -> {
                Button button = findButton(stage.getScene(), text);
                return button != null && !button.isDisabled();
            });
            if (enabled) {
                return;
            }
            Thread.sleep(100);
        }
        fail("Timed out waiting for button to enable: " + text);
    }

    protected void waitForSourceChange(Path source, String oldText, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (!Files.readString(source).equals(oldText)) {
                return;
            }
            Thread.sleep(100);
        }
        fail("Timed out waiting for the verified fix to modify the fixture.");
    }

    protected void waitForSourceContains(Path source, String token, int expected, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (occurrences(Files.readString(source), token) == expected) {
                return;
            }
            Thread.sleep(100);
        }
        fail("Timed out waiting for rollback to restore the expected source state.");
    }

    protected void waitForSourceEquals(Path source, String expected, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (expected.equals(Files.readString(source))) {
                return;
            }
            Thread.sleep(100);
        }
        fail("Timed out waiting for rollback to restore the original source.");
    }

    protected static <T> T onFx(Callable<T> action) throws Exception {
        if (Platform.isFxApplicationThread()) {
            return action.call();
        }
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(20, TimeUnit.SECONDS);
    }

    /** Replaces a native file/folder picker with a deterministic fixture path for end-to-end runs. */
    protected void setPrivateField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    protected Object getPrivateField(Object target, String name) throws Exception {
        return field(target, name);
    }

    private static Button findButton(Scene scene, String text) {
        for (Node node : descendants(scene.getRoot())) {
            if (node instanceof Button button && button.getText() != null) {
                String label = button.getText().strip();
                // UI buttons may include a leading icon glyph and spacing. Match the
                // visible action text so tests do not depend on decorative prefixes.
                if (label.equals(text) || label.endsWith(text)) {
                    return button;
                }
            }
        }
        return null;
    }

    /** Walks actual scene children so controls are found even before CSS lookup caches update. */
    private static java.util.List<Node> descendants(Node root) {
        java.util.List<Node> nodes = new java.util.ArrayList<>();
        collectDescendants(root, nodes);
        return nodes;
    }

    private static void collectDescendants(Node node, java.util.List<Node> nodes) {
        nodes.add(node);
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                collectDescendants(child, nodes);
            }
        }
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

    @SuppressWarnings("unchecked")
    private static <T> T field(Object target, String name) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return (T) field.get(target);
    }

}
