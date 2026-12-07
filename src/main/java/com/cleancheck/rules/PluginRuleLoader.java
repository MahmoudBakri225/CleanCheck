package com.cleancheck.rules;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Discovers user-supplied {@link Rule} implementations from the
 * {@code ~/.cleancheck/plugins/} folder.
 *
 * <h3>How to write a plugin rule</h3>
 * <ol>
 *   <li>Implement {@link Rule} in a Java project.</li>
 *   <li>Register the implementation in
 *       {@code META-INF/services/com.cleancheck.rules.Rule} inside the JAR.</li>
 *   <li>Place the JAR (or a directory) under {@code ~/.cleancheck/plugins/}.</li>
 *   <li>CleanCheck picks it up automatically on the next run.</li>
 * </ol>
 *
 * <p>Plugin rules run after all built-in rules and can be disabled with
 * {@code rules.disabled} in {@code cleancheck.properties} just like any other rule.
 */
public final class PluginRuleLoader {

    private static final Logger LOG = Logger.getLogger(PluginRuleLoader.class.getName());
    private static final String PLUGINS_DIR_NAME = ".cleancheck" + File.separator + "plugins";

    private PluginRuleLoader() {
    }

    /**
     * Loads all {@link Rule} implementations found in the user's plugin folder.
     * Returns an empty list (not an exception) when the folder is absent or empty.
     */
    public static List<Rule> loadAll() {
        Path pluginsDir = pluginsDirectory();
        if (!Files.isDirectory(pluginsDir)) {
            return List.of();
        }

        List<URL> urls = new ArrayList<>();
        try (Stream<Path> entries = Files.list(pluginsDir)) {
            entries.filter(p -> isJarOrDir(p)).forEach(p -> {
                try {
                    urls.add(p.toUri().toURL());
                } catch (IOException ex) {
                    LOG.warning("Could not add plugin path: " + p + " — " + ex.getMessage());
                }
            });
        } catch (IOException ex) {
            LOG.warning("Could not list plugin directory: " + ex.getMessage());
            return List.of();
        }

        if (urls.isEmpty()) {
            return List.of();
        }

        List<Rule> discovered = new ArrayList<>();
        // Parent class loader: share core CleanCheck types (Rule, Warning, etc.)
        URLClassLoader loader = new URLClassLoader(
                urls.toArray(URL[]::new),
                PluginRuleLoader.class.getClassLoader());
        try {
            ServiceLoader<Rule> serviceLoader = ServiceLoader.load(Rule.class, loader);
            var iterator = serviceLoader.iterator();
            while (iterator.hasNext()) {
                try {
                    Rule rule = iterator.next();
                    if (rule != null && rule.getName() != null) {
                        discovered.add(rule);
                        LOG.info("Loaded plugin rule: " + rule.getName()
                                + " from " + rule.getClass().getName());
                    }
                } catch (ServiceConfigurationError | LinkageError badPlugin) {
                    LOG.warning("Skipping invalid plugin rule: " + badPlugin.getMessage());
                }
            }
        } catch (ServiceConfigurationError | LinkageError badPlugin) {
            LOG.warning("Could not load plugin rules: " + badPlugin.getMessage());
        }
        if (discovered.isEmpty()) {
            try {
                loader.close();
            } catch (IOException ignored) {
                // ignore close error
            }
        }
        return List.copyOf(discovered);
    }

    private static Path pluginsDirectory() {
        String home = System.getProperty("user.home", ".");
        return Path.of(home, PLUGINS_DIR_NAME.split(File.separator.equals("\\") ? "\\\\" : File.separator));
    }

    private static boolean isJarOrDir(Path p) {
        if (Files.isDirectory(p)) return true;
        String name = p.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".jar");
    }
}
