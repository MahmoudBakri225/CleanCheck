package com.cleancheck.database;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;
import com.cleancheck.database.repository.IssueRepository;
import com.cleancheck.database.repository.ProjectRepository;
import com.cleancheck.database.repository.ScanRepository;
import com.cleancheck.database.service.IssueData;
import com.cleancheck.database.service.ScanPersistenceService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Database integration tests. Each test uses a temporary SQLite file and never touches the user's DB. */
class DatabasePersistenceTest {

    @TempDir
    Path temporaryDirectory;

    private String originalDatabasePath;

    @BeforeEach
    void initializeIsolatedDatabase() throws Exception {
        originalDatabasePath = System.getProperty("cleancheck.database.path");
        System.setProperty("cleancheck.database.path",
                temporaryDirectory.resolve("db/cleancheck-test.db").toString());
        DatabaseInitializer.initializeDatabase();
    }

    @AfterEach
    void restoreDatabasePath() {
        if (originalDatabasePath == null) {
            System.clearProperty("cleancheck.database.path");
        } else {
            System.setProperty("cleancheck.database.path", originalDatabasePath);
        }
    }

    @Test
    @DisplayName("Database initialization creates the schema, indexes, and current version")
    void schemaAndVersionAreCreatedIdempotently() throws Exception {
        // Purpose: checks that a fresh database contains the expected tables and migration metadata.
        DatabaseInitializer.initializeDatabase();
        try (Connection connection = DatabaseConnection.getConnection();
             Statement statement = connection.createStatement()) {
            assertEquals(2, pragmaInt(statement, "PRAGMA user_version"));
            assertTrue(hasRow(statement, "SELECT 1 FROM sqlite_master WHERE type='table' AND name='Project'"));
            assertTrue(hasRow(statement, "SELECT 1 FROM sqlite_master WHERE type='table' AND name='Scan'"));
            assertTrue(hasRow(statement, "SELECT 1 FROM sqlite_master WHERE type='table' AND name='Issue'"));
            assertTrue(hasRow(statement, "SELECT 1 FROM sqlite_master WHERE type='table' AND name='Baseline'"));
            assertTrue(hasRow(statement,
                    "SELECT 1 FROM sqlite_master WHERE type='index' AND name='ix_issue_scan_rule_file'"));
        }
    }

    @Test
    @DisplayName("Saving the same normalized project path updates its name instead of duplicating it")
    void projectSaveIsAnUpsertByNormalizedPath() throws Exception {
        // Purpose: ensures repeat scans of one folder continue using one Project row.
        Path projectFolder = Files.createDirectory(temporaryDirectory.resolve("project"));
        ProjectRepository projects = new ProjectRepository();

        int firstId = projects.saveProject("First name", projectFolder.toString());
        int secondId = projects.saveProject("Updated name", projectFolder.resolve(".").toString());

        assertEquals(firstId, secondId);
        assertEquals(firstId, projects.findProjectId(projectFolder.toString()));
        assertEquals(1, scalar("SELECT COUNT(*) FROM Project"));
        assertEquals("Updated name", stringValue("SELECT ProjectName FROM Project WHERE ProjectId = " + firstId));
    }

    @Test
    @DisplayName("A saved scan keeps its findings and summary counts")
    void scanAndFindingsPersistTogether() throws Exception {
        // Purpose: follows one completed scan from project record through its persisted issue snapshot.
        int projectId = new ProjectRepository().saveProject("Sample", temporaryDirectory.resolve("sample").toString());
        Warning finding = new Warning("src/Sample.java", 7, "String Comparison", Severity.WARNING,
                "Use value equality for strings.", "Use equals instead of ==.");

        int scanId = new ScanPersistenceService().save(projectId, 92, 1, 0, 1, 0, List.of(finding));

        List<IssueData> savedFindings = new IssueRepository().findByScan(scanId);
        assertEquals(1, savedFindings.size());
        assertEquals("String Comparison", savedFindings.get(0).ruleName());
        assertEquals("src/Sample.java", savedFindings.get(0).fileName());
        assertEquals(1, scalar("SELECT TotalIssues FROM Scan WHERE ScanId = " + scanId));
    }

    @Test
    @DisplayName("A failed finding insert rolls back its scan row")
    void failedIssueWriteRollsBackWholeScan() {
        // Purpose: verifies ScanPersistenceService's transaction does not leave a partial saved scan.
        int projectId = new ProjectRepository().saveProject("Atomic", temporaryDirectory.resolve("atomic").toString());
        Warning invalidFinding = new Warning("Sample.java", 1, "String Comparison", Severity.WARNING,
                null, "Suggestion");

        assertThrows(IllegalStateException.class,
                () -> new ScanPersistenceService().save(projectId, 80, 1, 0, 1, 0, List.of(invalidFinding)));
        assertEquals(0, scalar("SELECT COUNT(*) FROM Scan WHERE ProjectId = " + projectId));
        assertEquals(0, scalar("SELECT COUNT(*) FROM Issue"));
    }

    @Test
    @DisplayName("A baseline can move between a project's own scans but rejects another project's scan")
    void baselineIsProjectScopedAndCanBeUpdated() {
        // Purpose: protects the baseline relationship and prevents cross-project comparisons.
        ProjectRepository projects = new ProjectRepository();
        ScanRepository scans = new ScanRepository();
        int firstProject = projects.saveProject("First", temporaryDirectory.resolve("first").toString());
        int otherProject = projects.saveProject("Other", temporaryDirectory.resolve("other").toString());
        int firstScan = scans.saveScan(firstProject, 90, 0, 0, 0, 0);
        int secondScan = scans.saveScan(firstProject, 91, 0, 0, 0, 0);
        int otherScan = scans.saveScan(otherProject, 70, 2, 0, 2, 0);

        assertTrue(scans.setBaseline(firstProject, firstScan));
        assertFalse(scans.setBaseline(firstProject, otherScan));
        assertEquals(firstScan, scans.getBaselineScanId(firstProject));
        assertTrue(scans.setBaseline(firstProject, secondScan));
        assertEquals(secondScan, scans.getBaselineScanId(firstProject));
        assertNotEquals(firstProject, otherProject);
    }

    @Test
    @DisplayName("SQLite rejects an out-of-range quality score")
    void invalidQualityScoreIsRejectedByDatabaseConstraint() {
        // Purpose: checks the database itself enforces the score range, even if a caller bypasses the UI.
        int projectId = new ProjectRepository().saveProject("Constraint", temporaryDirectory.resolve("constraint").toString());
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> new ScanRepository().saveScan(projectId, 101, 0, 0, 0, 0));
        assertTrue(failure.getMessage().contains("Unable to save scan"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM Scan WHERE ProjectId = " + projectId));
    }

    @Test
    @DisplayName("Deleting a project cascades to its scans, findings, and baseline")
    void deletingProjectRemovesDependentHistory() throws Exception {
        // Purpose: verifies the foreign-key cascade behavior that keeps local history consistent.
        int projectId = new ProjectRepository().saveProject("Cascade", temporaryDirectory.resolve("cascade").toString());
        int scanId = new ScanRepository().saveScan(projectId, 88, 1, 0, 1, 0);
        new IssueRepository().saveIssue(scanId, "Sample.java", 3, "Empty Catch", "WARNING", "message", "suggestion");
        assertTrue(new ScanRepository().setBaseline(projectId, scanId));

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement delete = connection.prepareStatement("DELETE FROM Project WHERE ProjectId = ?")) {
            delete.setInt(1, projectId);
            assertEquals(1, delete.executeUpdate());
        }

        assertEquals(0, scalar("SELECT COUNT(*) FROM Project WHERE ProjectId = " + projectId));
        assertEquals(0, scalar("SELECT COUNT(*) FROM Scan WHERE ProjectId = " + projectId));
        assertEquals(0, scalar("SELECT COUNT(*) FROM Issue WHERE ScanId = " + scanId));
        assertEquals(0, scalar("SELECT COUNT(*) FROM Baseline WHERE ProjectId = " + projectId));
    }

    private int scalar(String sql) {
        try (Connection connection = DatabaseConnection.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            return result.next() ? result.getInt(1) : 0;
        } catch (Exception failure) {
            throw new AssertionError("Could not read test database value: " + sql, failure);
        }
    }

    private String stringValue(String sql) {
        try (Connection connection = DatabaseConnection.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            return result.next() ? result.getString(1) : null;
        } catch (Exception failure) {
            throw new AssertionError("Could not read test database text: " + sql, failure);
        }
    }

    private static int pragmaInt(Statement statement, String sql) throws Exception {
        try (ResultSet result = statement.executeQuery(sql)) {
            return result.next() ? result.getInt(1) : -1;
        }
    }

    private static boolean hasRow(Statement statement, String sql) throws Exception {
        try (ResultSet result = statement.executeQuery(sql)) {
            return result.next();
        }
    }
}
