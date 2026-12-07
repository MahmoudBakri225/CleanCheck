package com.cleancheck.application;

import com.cleancheck.analysis.Warning;
import com.cleancheck.config.RuleConfig;
import com.cleancheck.rules.RuleEngine;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.treewalk.TreeWalk;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads Java source files at a specific Git commit and runs the CleanCheck
 * rule engine over them so that callers can diff findings against the
 * working-tree results.
 *
 * Usage:
 * <pre>
 *   GitBaselineService git = new GitBaselineService(projectRoot);
 *   Optional&lt;List&lt;Warning&gt;&gt; baseline = git.warningsAtCommit("HEAD~1");
 * </pre>
 *
 * The class is intentionally stateless — create a new instance per request if
 * the working directory might have changed.
 */
public final class GitBaselineService {

    private final Path projectRoot;

    public GitBaselineService(Path projectRoot) {
        this.projectRoot = projectRoot.toAbsolutePath().normalize();
    }

    /**
     * Returns {@code true} when the project root (or one of its ancestors) is a
     * Git repository. Use this check before calling {@link #warningsAtCommit} so
     * callers can show a sensible message instead of an exception.
     */
    private Repository openRepository() throws IOException {
        FileRepositoryBuilder builder = new FileRepositoryBuilder()
                .findGitDir(projectRoot.toFile());
        if (builder.getGitDir() == null) {
            throw new IOException("No Git repository found at or above: " + projectRoot);
        }
        return builder.build();
    }

    public boolean isGitRepo() {
        try (Repository repo = openRepository()) {
            return repo.getDirectory() != null;
        } catch (IOException ignored) {
            return false;
        }
    }

    /**
     * Returns the short hash of HEAD (e.g. {@code "a1b2c3d"}) or
     * {@link Optional#empty()} when the project has no commits yet.
     */
    public Optional<String> headCommit() {
        try (Repository repo = openRepository()) {
            ObjectId head = repo.resolve("HEAD");
            if (head == null) return Optional.empty();
            return Optional.of(head.abbreviate(7).name());
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /**
     * Analyses all {@code .java} files at the given revision and returns the
     * resulting warnings. The revision can be anything JGit resolves: a branch
     * name, a tag, a commit hash, or a relative ref like {@code HEAD~1}.
     *
     * @param revision  Git revision spec
     * @return warnings found in the project at that revision, or empty list when
     *         the revision does not exist
     * @throws IOException  when the repository cannot be opened
     */
    public List<Warning> warningsAtCommit(String revision) throws IOException {
        try (Repository repo = openRepository()) {
            ObjectId revId = repo.resolve(revision);
            if (revId == null) {
                return List.of();
            }

            String prefix = "";
            if (!repo.isBare() && repo.getWorkTree() != null) {
                Path workTree = repo.getWorkTree().toPath().toAbsolutePath().normalize();
                if (projectRoot.startsWith(workTree) && !projectRoot.equals(workTree)) {
                    prefix = workTree.relativize(projectRoot).toString().replace('\\', '/') + "/";
                }
            }

            Map<String, String> sources = readSourcesAtRevision(repo, revId, prefix);
            if (sources.isEmpty()) {
                return List.of();
            }

            RuleEngine engine = new RuleEngine(RuleConfig.loadForProject(projectRoot));
            List<Warning> warnings = new ArrayList<>();
            for (Map.Entry<String, String> entry : sources.entrySet()) {
                warnings.addAll(engine.analyze(entry.getKey(), entry.getValue()));
            }
            warnings.addAll(engine.analyzeProject(sources));
            return ProjectAnalyzer.deduplicate(warnings);
        }
    }

    /**
     * Reads all {@code .java} files from the tree at the given revision.
     *
     * @return map from relative path ({@code com/example/Foo.java}) to source text
     */
    private static Map<String, String> readSourcesAtRevision(
            Repository repo, ObjectId revId, String prefix) throws IOException {

        Map<String, String> sources = new LinkedHashMap<>();

        try (RevWalk revWalk = new RevWalk(repo)) {
            RevCommit commit = revWalk.parseCommit(revId);
            try (TreeWalk treeWalk = new TreeWalk(repo);
                 ObjectReader reader = repo.newObjectReader()) {

                treeWalk.addTree(commit.getTree());
                treeWalk.setRecursive(true);

                while (treeWalk.next()) {
                    String path = treeWalk.getPathString();
                    if (!path.endsWith(".java") || (!prefix.isEmpty() && !path.startsWith(prefix))) {
                        continue;
                    }
                    String relative = prefix.isEmpty() ? path : path.substring(prefix.length());
                    ObjectId blobId = treeWalk.getObjectId(0);
                    byte[] bytes = reader.open(blobId).getBytes();
                    String source = new String(bytes, StandardCharsets.UTF_8);
                    sources.put(relative, source);
                }
            }
        }

        return sources;
    }

    /**
     * Convenience: computes the set of warnings that are NEW in the working tree
     * compared to {@code revision}.
     *
     * @param currentWarnings  findings from the current working tree
     * @param revision         baseline Git revision
     * @return warnings that did not exist at {@code revision}
     * @throws IOException when the repository cannot be opened
     */
    public List<Warning> newSinceCommit(
            List<Warning> currentWarnings, String revision) throws IOException {

        List<Warning> baseline = warningsAtCommit(revision);
        Map<String, Integer> baselineCounts = new HashMap<>();
        for (Warning w : baseline) {
            String key = w.getRuleName() + "|" + w.getFileName();
            baselineCounts.merge(key, 1, Integer::sum);
        }

        List<Warning> newOnes = new ArrayList<>();
        for (Warning w : currentWarnings) {
            String key = w.getRuleName() + "|" + w.getFileName();
            int remaining = baselineCounts.getOrDefault(key, 0);
            if (remaining > 0) {
                baselineCounts.put(key, remaining - 1);
            } else {
                newOnes.add(w);
            }
        }
        return newOnes;
    }
}
