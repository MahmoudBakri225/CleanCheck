package com.cleancheck.quality;

import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Collections;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the weighted quality scoring algorithm.
 */
class QualityScoreTest {

    private static Warning w(String rule, Severity sev) {
        return new Warning("Test.java", 1, rule, sev, "msg", "fix");
    }

    @Test
    // Purpose: Checks that a project with no findings receives a perfect score.
    void perfectScore_noIssues() {
        assertEquals(100, new QualityScore().calculate(List.of(), 1000));
    }

    @Test
    // Purpose: Checks that security findings reduce the score more than style findings.
    void securityRulesPenaliseMoreThanStyleRules() {
        QualityScore qs = new QualityScore();
        int styleScore    = qs.calculate(List.of(w("System Out", Severity.INFO)), 500);
        int securityScore = qs.calculate(List.of(w("SQL Injection", Severity.CRITICAL)), 500);
        assertTrue(securityScore < styleScore,
                "SQL Injection must penalise more than System Out");
    }

    @Test
    // Purpose: Checks that unusually many findings never push the score outside 0–100.
    void scoreClamped_between0and100() {
        List<Warning> manyIssues = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            manyIssues.add(w("SQL Injection", Severity.CRITICAL));
        }
        int score = new QualityScore().calculate(manyIssues, 50);
        assertTrue(score >= 0 && score <= 100, "Score must stay in [0, 100]");
    }

    @Test
    // Purpose: Checks that similar issue density produces comparable scores for differently sized projects.
    void densityNormalisation_sameIssueDensity_similarScore() {
        QualityScore qs = new QualityScore();
        Warning issue = w("Empty Catch", Severity.WARNING);
        int s1 = qs.calculate(List.of(issue), 100);
        List<Warning> ten = Collections.nCopies(10, issue);
        int s2 = qs.calculate(ten, 1000);
        assertEquals(s1, s2, "Equal issue density must produce equal scores");
    }

    @Test
    // Purpose: Checks the score-to-grade mapping for Excellent.
    void grade_excellent() {
        assertEquals("Excellent", new QualityScore().getRating(95));
    }

    @Test
    // Purpose: Checks the score-to-grade mapping for Good.
    void grade_good() {
        assertEquals("Good", new QualityScore().getRating(80));
    }

    @Test
    // Purpose: Checks the score-to-grade mapping for Fair.
    void grade_fair() {
        assertEquals("Fair", new QualityScore().getRating(60));
    }

    @Test
    // Purpose: Checks the score-to-grade mapping for Poor.
    void grade_poor() {
        assertEquals("Poor", new QualityScore().getRating(30));
    }
}
