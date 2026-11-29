package com.cleancheck.database.repository;

import com.cleancheck.database.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.nio.file.Path;

public class ProjectRepository {

    public int saveProject(String projectName, String projectPath) {
        if (projectName == null || projectName.isBlank()) {
            throw new IllegalArgumentException("Project name is required.");
        }
        if (projectPath == null || projectPath.isBlank()) {
            throw new IllegalArgumentException("Project path is required.");
        }
        String normalizedPath = Path.of(projectPath).toAbsolutePath().normalize().toString();
        String upsertSql = """
                INSERT INTO Project
                (
                    ProjectName,
                    ProjectPath,
                    CreatedAt
                )
                VALUES
                (
                    ?,
                    ?,
                    datetime('now')
                )
                ON CONFLICT(ProjectPath) DO UPDATE SET ProjectName = excluded.ProjectName
                RETURNING ProjectId
                """;

        try (Connection connection =
                     DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(upsertSql)) {
            statement.setString(1, projectName);
            statement.setString(2, normalizedPath);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getInt(1);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to save project.", e);
        }

        throw new IllegalStateException("Database did not return an ID for the saved project.");
    }

    /**
     * Looks up a project by its absolute normalised path.
     *
     * @return the ProjectId, or {@code -1} when no matching project is found
     */
    public int findProjectId(String projectPath) {
        String normalizedPath = Path.of(projectPath).toAbsolutePath().normalize().toString();
        String sql = "SELECT ProjectId FROM Project WHERE ProjectPath = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, normalizedPath);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to look up project: " + projectPath, e);
        }
        return -1;
    }
}
