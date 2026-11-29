package com.cleancheck.application;

import com.cleancheck.analysis.Warning;
import com.cleancheck.rules.RuleEngine;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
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
    public boolean isGitRepo() {
        try (Git git = Git.open(projectRoot.toFile())) {
            return git.getRepository().getDirectory() != null;
        } catch (IOException ignored) {
            return false;
        }
    }

    /**
     * Returns the short hash of HEAD (e.g. {@code "a1b2c3d"}) or
     * {@link Optional#empty()} when the project has no commits yet.
     */
    public Optional<String> headCommit() {
        try (Git git = Git.open(projectRoot.toFile())) {
            ObjectId head = git.getRepository().resolve("HEAD");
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
        try (Git git = Git.open(projectRoot.toFile())) {
            Repository repo = git.getRepository();
            ObjectId revId = repo.resolve(revision);
            if (revId == null) {
                return List.of();
            }

            Map<String, String> sources = readSourcesAtRevision(repo, revId);
            if (sources.isEmpty()) {
                return List.of();
            }

            RuleEngine engine = new RuleEngine();
            List<Warning> warnings = new ArrayList<>();
            for (Map.Entry<String, String> entry : sources.entrySet()) {
                warnings.addAll(engine.analyze(entry.getKey(), entry.getValue()));
            }
            warnings.addAll(engine.analyzeProject(sources));
            return warnings;
        }
    }

    /**
     * Reads all {@code .java} files from the tree at the given revision.
     *
     * @return map from relative path ({@code com/example/Foo.java}) to source text
     */
    private static Map<String, String> readSourcesAtRevision(
            Repository repo, ObjectId revId) throws IOException {

        Map<String, String> sources = new LinkedHashMap<>();

        try (RevWalk revWalk = new RevWalk(repo)) {
            RevCommit commit = revWalk.parseCommit(revId);
            try (TreeWalk treeWalk = new TreeWalk(repo);
                 ObjectReader reader = repo.newObjectReader()) {

                treeWalk.addTree(commit.getTree());
                treeWalk.setRecursive(true);

                while (treeWalk.next()) {
                    String path = treeWalk.getPathString();
                    if (!path.endsWith(".java")) {
                        continue;
                    }
                    ObjectId blobId = treeWalk.getObjectId(0);
                    byte[] bytes = reader.open(blobId).getBytes();
                    String source = new String(bytes, StandardCharsets.UTF_8);
                    sources.put(path, source);
                }
            }
        }

        return sources;
    }

    /**
     * Convenience: computes the set of warnings that are NEW in the working tree
     * compared to {@code revision}. Only the rule name + file + line are compared
     * so that trivial reformatting does not make everything look new.
     *
     * @param currentWarnings  findings from the current working tree
     * @param revision         baseline Git revision
     * @return warnings that did not exist at {@code revision}
     * @throws IOException when the repository cannot be opened
     */
    public List<Warning> newSinceCommit(
            List<Warning> currentWarnings, String revision) throws IOException {

        List<Warning> baseline = warningsAtCommit(revision);
        // build a lookup key: ruleName|fileName (line is intentionally excluded
        // so that code that just moved a few lines is not treated as new)
        java.util.Set<String> baselineKeys = new java.util.HashSet<>();
        for (Warning w : baseline) {
            baselineKeys.add(w.getRuleName() + "|" + w.getFileName());
        }

        List<Warning> newOnes = new ArrayList<>();
        for (Warning w : currentWarnings) {
            String key = w.getRuleName() + "|" + w.getFileName();
            if (!baselineKeys.contains(key)) {
                newOnes.add(w);
            }
        }
        return newOnes;
    }
}
