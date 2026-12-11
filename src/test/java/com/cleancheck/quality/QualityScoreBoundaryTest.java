package com.cleancheck.quality;

import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QualityScoreBoundaryTest {
    private final QualityScore score = new QualityScore();

    private static Warning warning(String rule, Severity severity) {
        return new Warning("Sample.java", 1, rule, severity, "message", "suggestion");
    }

    @Test
    // Purpose: checks the exact lower boundary of the Excellent rating.
    void ratingAt90IsExcellent() { assertEquals("Excellent", score.getRating(90)); }

    @Test
    // Purpose: checks the score immediately below Excellent maps to Good.
    void ratingAt89IsGood() { assertEquals("Good", score.getRating(89)); }

    @Test
    // Purpose: checks the lower boundary of the Good rating.
    void ratingAt75IsGood() { assertEquals("Good", score.getRating(75)); }

    @Test
    // Purpose: checks the score immediately below Good maps to Fair.
    void ratingAt74IsFair() { assertEquals("Fair", score.getRating(74)); }
    
   

    @Test
    // Purpose: checks the lower boundary of the Fair rating.
    void ratingAt50IsFair() { assertEquals("Fair", score.getRating(50)); }

    @Test
    // Purpose: checks the score immediately below Fair maps to Poor.
    void ratingAt49IsPoor() { assertEquals("Poor", score.getRating(49)); }

    @Test
    // Purpose: verifies score summaries count Critical, Warning, and Info findings separately.
    void countsEachSeveritySeparately() {
        List<Warning> findings = List.of(
                warning("SQL Injection", Severity.CRITICAL),
                warning("Empty Catch", Severity.WARNING),
                warning("System Out", Severity.INFO),
                warning("Another Issue", Severity.WARNING));
        assertEquals(1, score.countCritical(findings));
        assertEquals(2, score.countWarnings(findings));
        assertEquals(1, score.countInfo(findings));
    }

    @Test
    // Purpose: verifies rule weight lookup is case-insensitive.
    void ruleWeightLookupIsCaseInsensitive() {
        int titleCase = score.calculate(List.of(warning("SQL Injection", Severity.CRITICAL)), 100);
        int lowerCase = score.calculate(List.of(warning("sql injection", Severity.CRITICAL)), 100);
        assertEquals(titleCase, lowerCase);
    }

    @Test
    // Purpose: checks that a large clean project still receives a perfect score.
    void emptyFindingsKeepPerfectScoreForLargeProject() {
        assertEquals(100, score.calculate(List.of(), 100_000));
    }

    @Test
    // Purpose: ensures adding a finding cannot improve the project's quality score.
    void addingTheSameFindingDoesNotImproveScore() {
        Warning finding = warning("SQL Injection", Severity.CRITICAL);
        int one = score.calculate(List.of(finding), 500);
        int two = score.calculate(List.of(finding, finding), 500);
        assertTrue(two <= one, "Adding a finding must not improve the score");
    }
}
