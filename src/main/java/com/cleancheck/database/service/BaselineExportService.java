package com.cleancheck.database.service;

import com.cleancheck.database.repository.IssueRepository;
import com.cleancheck.database.repository.ProjectRepository;
import com.cleancheck.database.repository.ScanRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

/**
 * Exports and imports the baseline scan for a project so that teams can share
 * the same starting point across machines without having to replicate the full
 * SQLite database.
 *
 * <p>The export format is intentionally simple JSON: one object with the
 * project path, the baseline scan date, and every issue fingerprint.  The
 * design keeps external dependencies at zero — Java's built-in string
 * operations are used instead of a JSON library.
 *
 * <h3>CLI usage (via CiRunner):</h3>
 * <pre>
 *   --export-baseline /output/baseline.json
 *   --import-baseline /input/baseline.json
 * </pre>
 */
public final class BaselineExportService {

    private BaselineExportService() {
    }

    // -------------------------------------------------------------------------
    // Export
    // -------------------------------------------------------------------------

    /**
     * Writes the current baseline for {@code projectPath} to {@code destination}.
     *
     * @throws IOException  if the file cannot be written
     * @throws SQLException if the database query fails
     * @throws IllegalStateException if the project has no registered baseline
     */
    public static void export(String projectPath, Path destination)
            throws IOException, SQLException {

        ProjectRepository projects = new ProjectRepository();
        int projectId = projects.findProjectId(projectPath);
        if (projectId == -1) {
            throw new IllegalStateException(
                    "Project not found in CleanCheck database: " + projectPath);
        }

        ScanRepository scans = new ScanRepository();
        int baselineScanId = scans.getBaselineScanId(projectId);
        if (baselineScanId == -1) {
            throw new IllegalStateException(
                    "No baseline recorded for project: " + projectPath);
        }

        IssueRepository issues = new IssueRepository();
        List<IssueData> issueList = issues.findByScan(baselineScanId);

        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"cleancheck_baseline_version\": 1,\n");
        sb.append("  \"project_path\": ").append(jsonString(projectPath)).append(",\n");
        sb.append("  \"baseline_scan_id\": ").append(baselineScanId).append(",\n");
        sb.append("  \"issues\": [\n");

        for (int i = 0; i < issueList.size(); i++) {
            IssueData issue = issueList.get(i);
            sb.append("    {");
            sb.append("\"file\": ").append(jsonString(issue.fileName())).append(", ");
            sb.append("\"line\": ").append(issue.lineNumber()).append(", ");
            sb.append("\"rule\": ").append(jsonString(issue.ruleName())).append(", ");
            sb.append("\"severity\": ").append(jsonString(issue.severity())).append(", ");
            sb.append("\"message\": ").append(jsonString(issue.message()));
            sb.append("}");
            if (i < issueList.size() - 1) {
                sb.append(",");
            }
            sb.append("\n");
        }
        sb.append("  ]\n");
        sb.append("}\n");

        Files.createDirectories(destination.getParent() == null
                ? Path.of(".") : destination.getParent());
        Files.writeString(destination, sb.toString(), StandardCharsets.UTF_8);
    }

    // -------------------------------------------------------------------------
    // Simple JSON string helper (avoids pulling in a JSON library)
    // -------------------------------------------------------------------------
    private static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        return "\"" + value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t")
                + "\"";
    }
}
