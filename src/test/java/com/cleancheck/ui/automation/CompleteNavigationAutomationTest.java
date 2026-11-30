package com.cleancheck.ui.automation;

import java.nio.file.Files;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Reports each sidebar destination as a separate IDE test result. */
@ExtendWith(JavaFxRuntimeExtension.class)
class CompleteNavigationAutomationTest extends GuiAutomationSupport {

    @BeforeEach
    void openApplicationForNavigation() throws Exception {
        // Purpose: gives each page test a fresh application shell and isolated temporary project.
        var project = Files.createDirectory(temporaryDirectory.resolve("navigation-project"));
        launchGui(project);
    }

    @Test
    @DisplayName("01 - Home page opens")
    void homePageOpens() throws Exception {
        // Purpose: confirms the Home sidebar destination is connected to its page.
        navigateTo("Home");
    }

    @Test
    @DisplayName("02 - Dashboard page opens")
    void dashboardPageOpens() throws Exception {
        // Purpose: confirms the Dashboard sidebar destination is connected to its page.
        navigateTo("Dashboard");
    }

    @Test
    @DisplayName("03 - Analyze page opens")
    void analyzePageOpens() throws Exception {
        // Purpose: confirms the Analyze sidebar destination is connected to its page.
        navigateTo("Analyze");
    }

    @Test
    @DisplayName("04 - Scan Results page opens")
    void scanResultsPageOpens() throws Exception {
        // Purpose: confirms the Scan Results sidebar destination is connected to its page.
        navigateTo("Scan Results");
    }

    @Test
    @DisplayName("05 - Issues page opens")
    void issuesPageOpens() throws Exception {
        // Purpose: confirms the Issues sidebar destination is connected to its page.
        navigateTo("Issues");
    }

    @Test
    @DisplayName("06 - Security Review page opens")
    void securityReviewPageOpens() throws Exception {
        // Purpose: confirms the Security Review sidebar destination is connected to its page.
        navigateTo("Security Review");
    }

    @Test
    @DisplayName("07 - Metrics page opens")
    void metricsPageOpens() throws Exception {
        // Purpose: confirms the Metrics sidebar destination is connected to its page.
        navigateTo("Metrics");
    }

    @Test
    @DisplayName("08 - Regression page opens")
    void regressionPageOpens() throws Exception {
        // Purpose: confirms the Regression sidebar destination is connected to its page.
        navigateTo("Regression");
    }

    @Test
    @DisplayName("09 - Quality History page opens")
    void qualityHistoryPageOpens() throws Exception {
        // Purpose: confirms the Quality History sidebar destination is connected to its page.
        navigateTo("Quality History");
    }

    @Test
    @DisplayName("10 - Class Mode page opens")
    void classModePageOpens() throws Exception {
        // Purpose: confirms the Class Mode sidebar destination is connected to its page.
        navigateTo("Class Mode");
    }

    @Test
    @DisplayName("11 - Fix Verification page opens")
    void fixVerificationPageOpens() throws Exception {
        // Purpose: confirms the Fix Verification sidebar destination is connected to its page.
        navigateTo("Fix Verification");
    }

    @Test
    @DisplayName("12 - Rules page opens")
    void rulesPageOpens() throws Exception {
        // Purpose: confirms the Rules sidebar destination is connected to its page.
        navigateTo("Rules");
    }

    @Test
    @DisplayName("13 - About page opens")
    void aboutPageOpens() throws Exception {
        // Purpose: confirms the About sidebar destination is connected to its page.
        navigateTo("About");
    }
}
