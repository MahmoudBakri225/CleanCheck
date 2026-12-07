package com.cleancheck.application;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.edge.EdgeDriver;
import org.openqa.selenium.edge.EdgeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end Selenium WebDriver automation suite for CleanCheck's local Web Console ({@code /})
 * and standalone HTML dashboard report ({@code /dashboard}).
 */
class WebConsoleSeleniumTest {

    private static final String TEST_USER = "cleancheck-selenium";
    private static final String TEST_PASS = "selenium-password-2026";
    private static WebDriver sharedDriver;

    @TempDir
    Path temporaryDirectory;

    private WebServer.RunningServer runningServer;
    private URI baseUri;
    private Path sampleProject;
    private WebDriverWait wait;
    private String prevDbPath;
    private String prevUser;
    private String prevPass;

    @BeforeAll
    static void launchBrowser() {
        sharedDriver = tryStartHeadlessDriver();
    }

    @AfterAll
    static void closeBrowser() {
        if (sharedDriver != null) {
            sharedDriver.quit();
            sharedDriver = null;
        }
    }

    private static WebDriver tryStartHeadlessDriver() {
        try {
            EdgeOptions edge = new EdgeOptions();
            edge.addArguments("--headless=new", "--no-sandbox", "--disable-gpu",
                    "--disable-dev-shm-usage", "--window-size=1440,960");
            return new EdgeDriver(edge);
        } catch (Throwable ignored) {
            try {
                ChromeOptions chrome = new ChromeOptions();
                chrome.addArguments("--headless=new", "--no-sandbox", "--disable-gpu",
                        "--disable-dev-shm-usage", "--window-size=1440,960");
                return new ChromeDriver(chrome);
            } catch (Throwable ignoredToo) {
                return null;
            }
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        Assumptions.assumeTrue(sharedDriver != null,
                "Headless Edge/Chrome WebDriver is unavailable in this environment.");

        prevDbPath = System.getProperty("cleancheck.database.path");
        prevUser = System.getProperty("cleancheck.api.username");
        prevPass = System.getProperty("cleancheck.api.password");
        System.setProperty("cleancheck.api.username", TEST_USER);
        System.setProperty("cleancheck.api.password", TEST_PASS);
        System.setProperty("cleancheck.database.path",
                temporaryDirectory.resolve("database/cleancheck.db").toString());

        sampleProject = Files.createDirectory(temporaryDirectory.resolve("demo-app"));
        Files.writeString(sampleProject.resolve("InsecureSample.java"), """
                import java.sql.Connection;
                import java.sql.Statement;
                import java.util.List;

                public class InsecureSample {
                    private static final String API_KEY = "demo-secret-key-value-99";

                    public void queryUser(Connection conn, String user) throws Exception {
                        int threshold = 42;
                        Statement st = conn.createStatement();
                        st.executeQuery("SELECT * FROM users WHERE name = '" + user + "'");
                        if (threshold == 42) {
                            System.out.println("done");
                        }
                    }
                }
                """);

        runningServer = WebServer.start(sampleProject, 0);
        int port = runningServer.server().getAddress().getPort();
        baseUri = URI.create("http://127.0.0.1:" + port);
        wait = new WebDriverWait(sharedDriver, Duration.ofSeconds(10));
        sharedDriver.get(baseUri.toString() + "/");
        wait.until(ExpectedConditions.textToBePresentInElementLocated(By.id("healthPill"), "API UP"));
    }

    @AfterEach
    void tearDown() {
        if (runningServer != null) {
            runningServer.close();
        }
        restoreProperty("cleancheck.database.path", prevDbPath);
        restoreProperty("cleancheck.api.username", prevUser);
        restoreProperty("cleancheck.api.password", prevPass);
    }

    private static void restoreProperty(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }

    private void signInThroughUi(String username, String password) {
        WebElement userInput = sharedDriver.findElement(By.id("authUser"));
        WebElement passInput = sharedDriver.findElement(By.id("authPass"));
        userInput.clear();
        userInput.sendKeys(username);
        passInput.clear();
        passInput.sendKeys(password);
        sharedDriver.findElement(By.id("btnLogin")).click();
    }

    private void signInValid() {
        signInThroughUi(TEST_USER, TEST_PASS);
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("authPill"), "Signed in: " + TEST_USER));
    }

    @Test
    void homePageLoadsWithHealthPillAndLockedActionsWhenSignedOut() {
        assertTrue(sharedDriver.getTitle().contains("CleanCheck"));
        assertEquals("API UP", sharedDriver.findElement(By.id("healthPill")).getText().trim());
        assertEquals("Signed out", sharedDriver.findElement(By.id("authPill")).getText().trim());
        assertFalse(sharedDriver.findElement(By.id("btnAnalyze")).isEnabled());
        assertFalse(sharedDriver.findElement(By.id("btnCreateScan")).isEnabled());
        assertFalse(sharedDriver.findElement(By.id("btnLogout")).isEnabled());
    }

    @Test
    void wrongPasswordShowsErrorNoticeAndKeepsControlsDisabled() {
        signInThroughUi(TEST_USER, "wrong-password-attempt");

        WebElement notice = wait.until(
                ExpectedConditions.visibilityOfElementLocated(By.id("authNotice")));
        assertTrue(notice.getDomAttribute("class").contains("notice-error"));
        assertFalse(sharedDriver.findElement(By.id("btnAnalyze")).isEnabled());
        assertEquals("Signed out", sharedDriver.findElement(By.id("authPill")).getText().trim());
    }

    @Test
    void validLoginUnlocksConsoleAndWhoAmIReturnsUsername() {
        signInValid();

        assertTrue(sharedDriver.findElement(By.id("btnAnalyze")).isEnabled());
        assertTrue(sharedDriver.findElement(By.id("btnCreateScan")).isEnabled());

        sharedDriver.findElement(By.id("btnMe")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("respMeta"), "GET /api/v1/auth/me -> HTTP 200"));
        assertTrue(sharedDriver.findElement(By.id("respJson")).getText().contains(TEST_USER));
    }

    @Test
    void readOnlyAnalyzeRendersKpiCardsAndIssuesTable() {
        signInValid();

        sharedDriver.findElement(By.id("btnAnalyze")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("respMeta"), "GET /api/v1/scan -> HTTP 200"));
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("kpiRow")));

        assertEquals("1", sharedDriver.findElement(By.id("kFiles")).getText().trim());
        int totalIssues = Integer.parseInt(sharedDriver.findElement(By.id("kIssues")).getText().trim());
        assertTrue(totalIssues >= 2, "Expected findings rendered in KPI count");

        List<WebElement> rows = sharedDriver.findElements(By.cssSelector("#issuesBody tr"));
        assertEquals(totalIssues, rows.size());
    }

    @Test
    void severityDropdownAndSearchInputFilterIssuesTableInDom() {
        signInValid();

        sharedDriver.findElement(By.id("btnAnalyze")).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("issuesPanel")));
        int initialRows = sharedDriver.findElements(By.cssSelector("#issuesBody tr")).size();
        assertTrue(initialRows >= 2);

        Select sev = new Select(sharedDriver.findElement(By.id("sevFilter")));
        sev.selectByValue("CRITICAL");
        int criticalRows = sharedDriver.findElements(By.cssSelector("#issuesBody tr")).size();
        assertTrue(criticalRows > 0 && criticalRows <= initialRows);

        sev.selectByValue("ALL");
        WebElement search = sharedDriver.findElement(By.id("issueSearch"));
        search.sendKeys("SQL Injection");
        List<WebElement> filteredRows = sharedDriver.findElements(By.cssSelector("#issuesBody tr"));
        assertFalse(filteredRows.isEmpty());
        assertTrue(filteredRows.get(0).getText().contains("SQL Injection"));
    }

    @Test
    void persistScansSetBaselineViewHistoryAndCompareInUi() {
        signInValid();

        sharedDriver.findElement(By.id("btnCreateScan")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("respMeta"), "POST /api/v1/scans -> HTTP 201"));
        String firstScanId = sharedDriver.findElement(By.id("inScanId")).getDomProperty("value");

        WebElement baseInput = sharedDriver.findElement(By.id("inBaselineId"));
        baseInput.clear();
        baseInput.sendKeys(firstScanId);
        sharedDriver.findElement(By.id("btnPutBase")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("respMeta"), "baseline -> HTTP 200"));

        sharedDriver.findElement(By.id("btnCreateScan")).click();
        wait.until(ExpectedConditions.not(
                ExpectedConditions.domPropertyToBe(sharedDriver.findElement(By.id("inScanId")), "value", firstScanId)));

        sharedDriver.findElement(By.id("btnHistory")).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("historyWrap")));
        assertTrue(sharedDriver.findElements(By.cssSelector("#historyBody tr")).size() >= 2);

        sharedDriver.findElement(By.id("btnCompare")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("respMeta"), "/api/v1/scans/compare/"));
        assertTrue(sharedDriver.findElement(By.id("respMeta")).getText().contains("HTTP 200"));
        assertTrue(sharedDriver.findElement(By.id("respJson")).getText().contains("scoreChange"));
    }

    @Test
    void baselinePutGetPatchAndDeleteWorkflowWorksThroughButtons() {
        signInValid();

        sharedDriver.findElement(By.id("btnCreateScan")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("respMeta"), "POST /api/v1/scans -> HTTP 201"));
        String scanOne = sharedDriver.findElement(By.id("inScanId")).getDomProperty("value");

        sharedDriver.findElement(By.id("btnPutBase")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("respMeta"), "baseline -> HTTP 200"));

        sharedDriver.findElement(By.id("btnCreateScan")).click();
        wait.until(ExpectedConditions.not(
                ExpectedConditions.domPropertyToBe(sharedDriver.findElement(By.id("inScanId")), "value", scanOne)));

        sharedDriver.findElement(By.id("btnPatchBase")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("respMeta"), "PATCH /api/v1/projects/"));
        assertTrue(sharedDriver.findElement(By.id("respMeta")).getText().contains("HTTP 200"));

        sharedDriver.findElement(By.id("btnGetBase")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("respMeta"), "GET /api/v1/projects/"));

        sharedDriver.findElement(By.id("btnDelBase")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("respMeta"), "DELETE /api/v1/projects/"));
        assertTrue(sharedDriver.findElement(By.id("respMeta")).getText().contains("HTTP 204"));
    }

    @Test
    void dashboardRouteRendersStandaloneHtmlReportInBrowser() {
        sharedDriver.get(baseUri.toString() + "/dashboard");
        wait.until(ExpectedConditions.presenceOfElementLocated(By.tagName("body")));

        String bodyText = sharedDriver.findElement(By.tagName("body")).getText();
        assertTrue(sharedDriver.getTitle().contains("CleanCheck"));
        assertTrue(bodyText.contains("Security Review"));
        assertTrue(bodyText.contains("InsecureSample.java"));
    }

    @Test
    void logoutRevokesTokenAndLocksProtectedControls() {
        signInValid();

        sharedDriver.findElement(By.id("btnLogout")).click();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.id("authPill"), "Signed out"));

        assertFalse(sharedDriver.findElement(By.id("btnAnalyze")).isEnabled());
        assertFalse(sharedDriver.findElement(By.id("btnCreateScan")).isEnabled());
        assertTrue(sharedDriver.findElement(By.id("authNotice")).getText().contains("revoked"));
    }

    @Test
    void clearJsonButtonResetsResponseInspectorPanel() {
        sharedDriver.findElement(By.id("btnClearJson")).click();

        assertEquals("Cleared", sharedDriver.findElement(By.id("respMeta")).getText().trim());
        assertEquals("", sharedDriver.findElement(By.id("respJson")).getText().trim());
    }
}
