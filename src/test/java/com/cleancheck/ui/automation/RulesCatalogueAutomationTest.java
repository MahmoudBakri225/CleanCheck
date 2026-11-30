package com.cleancheck.ui.automation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Reports rule search and reset as separate cases, matching the manual Rules-page checks. */
@ExtendWith(JavaFxRuntimeExtension.class)
class RulesCatalogueAutomationTest extends GuiAutomationSupport {

    private static final String SEARCH_PROMPT = "Search rules by name, category or keyword…";

    @BeforeEach
    void openRulesCatalogue() throws Exception {
        // Purpose: starts the Rules page with a new app instance so each search case is independent.
        var project = Files.createDirectory(temporaryDirectory.resolve("rules-project"));
        launchGui(project);
        clickButton("Rules");
    }

    @Test
    @DisplayName("Rules - search finds String Comparison")
    void searchFindsStringComparisonRule() throws Exception {
        // Purpose: reproduces searching the catalogue for the rule that appeared in the scan findings.
        enterSearchText(SEARCH_PROMPT, "String Comparison");
        assertTrue(hasVisibleText("String Comparison"),
                "Searching by rule name should keep the matching rule visible.");
        assertFalse(hasVisibleText("No rules match this filter."),
                "A matching rule should not display the empty-results message.");
    }

    @Test
    @DisplayName("Rules - clearing search restores all 38 rules")
    void clearingSearchRestoresRuleCatalogue() throws Exception {
        // Purpose: verifies a no-match query can be cleared and restore the complete catalogue seen manually.
        enterSearchText(SEARCH_PROMPT, "no-such-rule-xyzz");
        waitForLabelText("No rules match this filter", Duration.ofSeconds(5));
        enterSearchText(SEARCH_PROMPT, "");
        assertTrue(hasVisibleText("String Comparison"), "Clearing search should restore the catalogue.");
        assertTrue(hasVisibleText("38"), "The restored catalogue should show the observed total of 38 rules.");
    }
}
