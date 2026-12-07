package com.cleancheck.database.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IssueComparisonServiceTest {

    @Test
    void exactLineMatchIsNotStolenByEarlierResolvedDuplicateIssue() {
        IssueData prevLine10 = new IssueData("A.java", 10, "Magic Number", "INFO", "Magic number 42 found.", "Fix", null);
        IssueData prevLine20 = new IssueData("A.java", 20, "Magic Number", "INFO", "Magic number 42 found.", "Fix", null);
        IssueData currLine20 = new IssueData("A.java", 20, "Magic Number", "INFO", "Magic number 42 found.", "Fix", null);

        IssueComparisonService.ComparisonResult result =
                IssueComparisonService.compareIssues(List.of(prevLine10, prevLine20), List.of(currLine20));

        assertEquals(1, result.getResolvedIssues());
        assertEquals(1, result.getUnchangedIssues());
        assertEquals(0, result.getMovedIssues());
        assertEquals(0, result.getNewIssues());
    }
}
