package com.cleancheck.ui;

import com.cleancheck.analysis.Warning;
import com.cleancheck.analysis.Severity;
import com.cleancheck.application.CleanCheck;
import com.cleancheck.application.AnalysisResult;
import com.cleancheck.application.ProjectAnalyzer;
import com.cleancheck.report.ReportWriter;
import com.cleancheck.fix.FixEngine;
import com.cleancheck.fix.VerifiedFix;
import com.cleancheck.fix.FixVerificationService;
import com.cleancheck.rules.RuleEducation;

import static com.cleancheck.ui.UiKit.*;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Separator;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.input.MouseButton;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * CleanCheck - Java Static Code Quality Analyzer
 *
 * Layout: dark header + project strip on top, sidebar on the left, one page at
 * a time in the centre (Dashboard, Scan Results, Issues, Metrics, Rules,
 * About).
 */
public class CleanCheckGUI extends Application {

    // =========================================================
    // PALETTE
    // =========================================================
    private static final String BG = GuiTheme.BG;
    private static final String CARD = GuiTheme.CARD;
    private static final String HEADER_BG = GuiTheme.HEADER_BG;
    private static final String PRIMARY = GuiTheme.PRIMARY;
    private static final String TEXT = GuiTheme.TEXT;
    private static final String MUTED = GuiTheme.MUTED;
    private static final String BORDER = GuiTheme.BORDER;
    private static final String CRITICAL = GuiTheme.CRITICAL;
    private static final String WARNING = GuiTheme.WARNING;
    private static final String INFO = GuiTheme.INFO;
    private static final String SUCCESS = GuiTheme.SUCCESS;

    private static final String FOLDER = "\uD83D\uDCC1  ";
    private static final String PROJECT_CHIP = "-fx-text-fill: #E2E8F0; -fx-font-size: 13px; -fx-font-weight: bold;"
            + "-fx-background-color: rgba(255,255,255,0.08); -fx-background-radius: 999;"
            + "-fx-border-color: rgba(255,255,255,0.14); -fx-border-radius: 999; -fx-padding: 6 14 6 14;";

    // =========================================================
    // STATE
    // =========================================================
    private final Map<String, Node> pages = new LinkedHashMap<>();
    private final Map<String, Button> navButtons = new LinkedHashMap<>();
    private StackPane pageHost;

    private Path projectPath;
    private boolean analysisRunning;
    private boolean fixRunning;
    private Button startButton;

    private BorderPane rootPane;
    private boolean darkMode = true;
    private final RegressionPage regressionPage = new RegressionPage(() -> projectPath);

    /** Result of the last Analyze run (with its baseline comparison); used by the Report export. */
    private volatile AnalysisResult lastAnalysis;
    private Function<Stage, File> projectFolderPicker = this::showProjectFolderDialog;
    private Function<Stage, File> reportTargetPicker = this::showReportSaveDialog;
    private final QualityHistoryPage historyPage = new QualityHistoryPage(() -> projectPath);
    private Label projectLabel;
    private Label statusLabel;

    private final RecentProjects recentProjects;
    private HomePage homePage;
    private AnalyzePage analyzePage;
    private final IssueExplanationPanel explanation = new IssueExplanationPanel();
    private final CodeReviewPanel codeReview = new CodeReviewPanel();

    // dashboard
    private final DashboardController dashboard = new DashboardController();

    // issues state lives in IssuesWorkspace


    // metrics + raw output
    private final ScanResultsPage resultsPage = new ScanResultsPage();
    private final MetricsPage metricsPage = new MetricsPage();
    private final SecurityReviewPage securityPage = new SecurityReviewPage();

    // class mode page
    private final ClassModeController classMode = new ClassModeController(
            () -> (Stage) pageHost.getScene().getWindow(),
            this::setStatus
    );
    private IssuesWorkspace issues;
    private FixCoordinator fix;
    private AnalysisCoordinator analysis;

    public CleanCheckGUI() {
        this(RecentProjects.standard());
    }

    /** Package-private injection point for isolated UI automation tests. */
    CleanCheckGUI(RecentProjects recentProjects) {
        this.recentProjects = java.util.Objects.requireNonNull(recentProjects);
    }


    // =========================================================
    // START
    // =========================================================
    @Override
    public void start(Stage stage) {

        BorderPane root = new BorderPane();

        rootPane = root;
        root.setStyle(GuiTheme.rootStyle(darkMode));

        root.setTop(createHeader(stage));
        root.setLeft(createSidebar());

        pageHost = new StackPane();

        root.setCenter(pageHost);

        issues = new IssuesWorkspace(
                explanation,
                codeReview,
                this::applySelectedFix,
                this::rollbackLastFix,
                () -> projectPath,
                this::setStatus,
                () -> analysisRunning || fixRunning
        );
        issues.setRollbackUpdater(this::updateRollbackAvailability);

        fix = new FixCoordinator(new FixCoordinator.Host() {
            public Path projectPath() { return projectPath; }
            public boolean analysisRunning() { return analysisRunning; }
            public boolean fixRunning() { return fixRunning; }
            public void setFixRunning(boolean value) { fixRunning = value; }
            public void setStatus(String text, String color) { CleanCheckGUI.this.setStatus(text, color); }
            public void showAlert(String title, Alert.AlertType type, String message) { CleanCheckGUI.this.showAlert(title, type, message); }
            public Button startButton() { return startButton; }
            public IssuesWorkspace issues() { return issues; }
            public void requestAnalysis() { startAnalysis(); }
            public boolean analysisRunningOrFix() { return analysisRunning || fixRunning; }
            public DashboardController dashboard() { return dashboard; }
            public javafx.scene.layout.Pane rootPane() { return rootPane; }
        });

        analysis = new AnalysisCoordinator(new AnalysisCoordinator.Host() {
            public Path projectPath() { return projectPath; }
            public boolean analysisRunning() { return analysisRunning; }
            public boolean fixRunning() { return fixRunning; }
            public void setAnalysisRunning(boolean value) { analysisRunning = value; }
            public void setStatus(String text, String color) { CleanCheckGUI.this.setStatus(text, color); }
            public Button startButton() { return startButton; }
            public IssuesWorkspace issues() { return issues; }
            public ScanResultsPage resultsPage() { return resultsPage; }
            public DashboardController dashboard() { return dashboard; }
            public MetricsPage metricsPage() { return metricsPage; }
            public SecurityReviewPage securityPage() { return securityPage; }
            public RegressionPage regressionPage() { return regressionPage; }
            public QualityHistoryPage historyPage() { return historyPage; }
            public BorderPane rootPane() { return rootPane; }
            public RecentProjects recentProjects() { return recentProjects; }
            public void clearIssueDetails() { CleanCheckGUI.this.clearIssueDetails(); }
            public void updateRollbackAvailability() { CleanCheckGUI.this.updateRollbackAvailability(); }
            public void updateHotspots() { CleanCheckGUI.this.updateHotspots(); }
            public AnalysisResult lastAnalysis() { return lastAnalysis; }
            public void setLastAnalysis(AnalysisResult result) { lastAnalysis = result; }
            public FixCoordinator fix() { return fix; }
        });


        homePage = new HomePage(() -> chooseProject(stage), recentProjects::list, this::openProject,
                this::navigate, recentProjects::remove);
        pages.put("Home", scroll(homePage.create()));

        pages.put(
                "Dashboard",
                scroll(dashboard.create())
        );

        analyzePage = new AnalyzePage(this::startAnalysis, () -> chooseProject(stage), () -> projectPath);
        pages.put("Analyze", scroll(analyzePage.create()));

        pages.put(
                "Scan Results",
                scroll(resultsPage.create())
        );

        // Issues manages its own ListView scrolling — do not wrap in outer ScrollPane
        pages.put("Issues", createIssuesPage());

        pages.put(
                "Security Review",
                scroll(securityPage.create())
        );

        pages.put(
                "Metrics",
                scroll(metricsPage.create())
        );

        pages.put(
                "Regression",
                scroll(regressionPage.create())
        );

        pages.put(
                "Quality History",
                scroll(historyPage.create())
        );

        pages.put(
                "Class Mode",
                scroll(classMode.createPage())
        );

        pages.put(
                "Fix Verification",
                scroll(FixVerificationPage.create())
        );

        pages.put(
                "Rules",
                scroll(RulesPage.create())
        );

        pages.put(
                "About",
                scroll(AboutPage.create())
        );

        showPage("Home");

        Scene scene
                = new Scene(
                        root,
                        1350,
                        850
                );

        applyStylesheet(scene);

        stage.setTitle(
                "CleanCheck \u2014 Code Quality Analysis"
        );

        stage.setScene(scene);

        stage.setMinWidth(1100);
        stage.setMinHeight(700);
        stage.setMaximized(true);

        stage.show();
    }

    private void applyStylesheet(Scene scene) {
        java.net.URL css = CleanCheckGUI.class.getResource("cleancheck.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }
    }

    private void toggleTheme(Button themeButton) {
        darkMode = !darkMode;
        rootPane.setStyle(GuiTheme.rootStyle(darkMode));
        themeButton.setText(darkMode ? "\u2600  Light" : "\u263E  Dark");
    }

    // =========================================================
    // HEADER
    // =========================================================
    private VBox createHeader(Stage stage) {

        // Use the transparent project logo so the wordmark and tagline stay visible.
        Image logoImage = new Image(CleanCheckGUI.class
                .getResource("/com/cleancheck/ui/cleancheck-logo-transparent.png").toExternalForm(), true);
        ImageView logo = new ImageView(logoImage);
        logo.setFitWidth(140);
        logo.setFitHeight(126);
        logo.setPreserveRatio(true);
        logo.setSmooth(true);

        Region vline = new Region();
        vline.setPrefSize(1, 126);
        vline.setStyle("-fx-background-color: #334155;");

        if (projectLabel == null) {
            projectLabel = new Label(FOLDER + "No project selected");
        }
        projectLabel.setStyle(PROJECT_CHIP);
        projectLabel.setMaxWidth(520);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button themeButton = button(darkMode ? "\u2600  Light" : "\u263E  Dark", "#334155");
        themeButton.setOnAction(e -> toggleTheme(themeButton));

        Button chooseButton = button("Project", "#334155");
        chooseButton.setOnAction(e -> chooseProject(stage));

        Button reportButton = button("Report", "#7C3AED");
        reportButton.setOnAction(e -> exportHtmlReport(stage));

        startButton = button("Scan", "#4F46E5");
        startButton.setOnAction(e -> startAnalysis());

        HBox topBar = new HBox(14, logo, vline, projectLabel, spacer, themeButton, chooseButton, reportButton, startButton);
        topBar.setAlignment(Pos.CENTER_LEFT);
        topBar.setPadding(new Insets(8, 24, 8, 24));
        topBar.setStyle(GuiTheme.headerStyle());

        if (statusLabel == null) {
            statusLabel = new Label();
        }
        setStatus("Ready", SUCCESS);

        Region strip = new Region();
        HBox.setHgrow(strip, Priority.ALWAYS);

        HBox statusStrip = new HBox(16, new Label(""), strip, statusLabel);
        // keep project path only in header for Figma look; status on right
        statusStrip.setAlignment(Pos.CENTER_LEFT);
        statusStrip.setPadding(new Insets(8, 24, 8, 24));
        statusStrip.setStyle(GuiTheme.statusStripStyle());
        statusLabel.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px; -fx-font-weight: bold;");

        return new VBox(topBar, statusStrip);
    }

    private void setStatus(
            String text,
            String color
    ) {

        statusLabel.setText("\u25CF  " + text);

        statusLabel.setStyle(
                "-fx-text-fill: " + color + ";"
                + "-fx-font-size: 13px;"
                + "-fx-font-weight: bold;"
        );
    }

    /** Saves a standalone HTML report of the selected project (read-only: re-analyzes, never edits sources). */
    private void exportHtmlReport(Stage stage) {

        if (projectPath == null) {
            setStatus("Please select a project first.", WARNING);
            return;
        }

        File target = reportTargetPicker.apply(stage);
        if (target == null) {
            return;
        }

        final Path root = projectPath;
        setStatus("Exporting report...", MUTED);

        Thread thread = new Thread(() -> {
            try {
                // Fresh read-only scan; the baseline comparison of the last Analyze run is attached
                // only if the code has not changed since (same findings), never stale numbers.
                AnalysisResult analysis = new ProjectAnalyzer().analyze(root)
                        .withRegressionFrom(lastAnalysis);
                String written = ReportWriter.write(analysis, target.toPath());
                Platform.runLater(() -> setStatus(
                        "\u2714  Report exported: " + written, SUCCESS));
            } catch (IOException | RuntimeException ex) {
                Platform.runLater(() -> setStatus(
                        "Report export failed: " + ex.getMessage(), CRITICAL));
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    private File showReportSaveDialog(Stage stage) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export report");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("HTML report (*.html)", "*.html"),
                new FileChooser.ExtensionFilter("PDF report (*.pdf)", "*.pdf"),
                new FileChooser.ExtensionFilter("JSON (*.json)", "*.json"),
                new FileChooser.ExtensionFilter("SARIF for GitHub Code Scanning (*.sarif)", "*.sarif"),
                new FileChooser.ExtensionFilter("CSV for spreadsheets (*.csv)", "*.csv")
        );
        String name = projectPath.getFileName() == null
                ? "CleanCheck"
                : projectPath.getFileName().toString();
        chooser.setInitialFileName(name + "_Report.html");

        return chooser.showSaveDialog(stage);
    }

    // =========================================================
    // SIDEBAR
    // =========================================================
    private VBox createSidebar() {
        return AppShell.createSidebar(navButtons, this::navigate);
    }

    private void styleNav(Button b, boolean selected) {
        AppShell.styleNav(b, selected);
    }


    /**
     * User-initiated navigation: clears the status line first, so a message about one page
     * (for example "No automatic fix for the selected issue.") does not follow the user around.
     */
    private void navigate(String name) {
        if (statusLabel != null) {
            setStatus("Ready", SUCCESS);
        }
        showPage(name);
    }

    private void showPage(
            String name
    ) {

        pageHost
                .getChildren()
                .setAll(
                        pages.get(name)
                );

        navButtons.forEach(
                (key, b)
                -> styleNav(
                        b,
                        key.equals(name)
                )
        );

        if ("Analyze".equals(name) && analyzePage != null) {
            analyzePage.refresh();
        } else if ("Home".equals(name) && homePage != null) {
            homePage.refresh();
        }
    }

    /** Opens a project chosen from Home (recent list or drag and drop). */
    private void openProject(Path path) {
        if (fixRunning) {
            setStatus("Wait for the verified fix to finish before changing projects.", WARNING);
            return;
        }
        projectPath = path;
        updateRollbackAvailability();
        if (projectLabel != null) {
            Path name = path.getFileName();
            projectLabel.setText(FOLDER + (name == null ? path.toString() : name.toString()));
            projectLabel.setTooltip(new javafx.scene.control.Tooltip(path.toAbsolutePath().toString()));
        }
        clearIssueDetails();
        showPage("Dashboard");
        setStatus("Project ready: " + path.getFileName(), SUCCESS);
    }

    // =========================================================
    // DASHBOARD
    // =========================================================
    // =========================================================
    // ISSUES PAGE
    // =========================================================
    private VBox createIssuesPage() {
        return issues.createPage();
    }

    // =========================================================
    // ISSUE DETAILS
    // =========================================================
    private void showIssueDetails(IssueRow issue) {
        issues.showIssueDetails(issue);
    }

    private void clearIssueDetails() {
        issues.clearIssueDetails();
    }

    private void loadCodePreview(
            String fileName,
            String lineText
    ) {
        IssueRow focus = issues.issuesTable == null ? null : issues.issuesTable.getSelectionModel().getSelectedItem();
        if (focus != null && !(fileName.equals(focus.getFile()) && lineText.equals(focus.getLine()))) {
            focus = null;
        }
        codeReview.show(projectPath, fileName, lineText, focus, issues.allIssues);
    }

    // =========================================================
    // APPLY FIX
    // =========================================================
    private void applySelectedFix() {
        fix.applySelectedFix();
    }

    private void finishVerifiedFix(IssueRow issue, String fileName, String rule, FixCoordinator.FixExecution execution) {
        fix.finishVerifiedFix(issue, fileName, rule, execution);
    }

    private void rollbackLastFix() {
        fix.rollbackLastFix();
    }

    private void updateRollbackAvailability() {
        fix.updateRollbackAvailability();
    }

    private void showAlert(
            String title,
            Alert.AlertType alertType,
            String message
    ) {

        Alert alert
                = new Alert(
                        alertType
                );

        alert.setTitle(title);
        alert.setHeaderText(null);

        alert.setContentText(
                message == null
                        ? "Unknown error."
                        : message
        );

        alert.showAndWait();
    }

    // =========================================================
    // PROJECT + ANALYSIS
    // =========================================================
    private void chooseProject(
            Stage stage
    ) {
        File selected = projectFolderPicker.apply(stage);

        if (selected == null) {
            return;
        }

        openProject(selected.toPath());
    }

    private File showProjectFolderDialog(Stage stage) {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Java Project");
        return chooser.showDialog(stage);
    }

    private void startAnalysis() {
        analysis.startAnalysis();
    }

    private void verifyLastFixAfterAnalysis() {
        analysis.verifyLastFixAfterAnalysis();
    }

    private void parseIssues(String output, AnalysisResult analysisResult) {
        analysis.parseIssues(output, analysisResult);
    }

    private void applyIssuesFilter() {
        issues.applyIssuesFilter();
    }

    private void applySeverityFilter() {
        issues.applySeverityFilter();
    }

    // =========================================================
    // HOTSPOTS
    // =========================================================
    private void updateHotspots() {

        metricsPage.show(issues.allIssues, dashboard.lastScore());
        securityPage.show(issues.allIssues);
    }

    // =========================================================
    // SMALL UI HELPERS
    // =========================================================
    private String severityColor(
            String severity
    ) {

        if (severity == null) {
            return TEXT;
        }

        switch (severity.toUpperCase()) {

            case "CRITICAL":
                return CRITICAL;

            case "WARNING":
                return WARNING;

            case "INFO":
                return INFO;

            default:
                return TEXT;
        }
    }

    // =========================================================
    // MAIN
    // =========================================================
    public static void main(
            String[] args
    ) {

        launch(args);
    }
}
