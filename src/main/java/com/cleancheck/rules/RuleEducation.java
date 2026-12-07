package com.cleancheck.rules;

import com.cleancheck.security.SecurityCatalog;

import java.util.Map;

/** Short learning notes shown next to each finding. */
public final class RuleEducation {

    private static final Map<String, String> NOTES = Map.ofEntries(
            Map.entry("Encapsulation", note(
                    "Encapsulation",
                    "Non-private fields can be changed from outside the class and break object state.",
                    "private String name;")),
            Map.entry("Empty Method", note(
                    "No dead code",
                    "An empty method usually means unfinished work or unused code.",
                    "Implement the logic or remove the method.")),
            Map.entry("Empty If", note(
                    "Clear control flow",
                    "An empty if-block hides incomplete logic.",
                    "if (ready) { process(); }")),
            Map.entry("Empty While", note(
                    "Clear loops",
                    "An empty while-loop is incomplete or useless.",
                    "while (hasNext) { process(); }")),
            Map.entry("Infinite Loop", note(
                    "Safe loops",
                    "while(true) without a clear exit can freeze the program.",
                    "while (running) { if (done) break; }")),
            Map.entry("Too Many Parameters", note(
                    "Parameter Object",
                    "Too many parameters make methods hard to read and test.",
                    "Group related values into a small object.")),
            Map.entry("Naming Convention", note(
                    "Meaningful names",
                    "Clear names reduce reading time and mistakes.",
                    "ClassName / methodName / fieldName")),
            Map.entry("Data Type", note(
                    "Type safety",
                    "Invalid or unsuitable types cause bugs or weak precision.",
                    "Use String (not string). Prefer BigDecimal for money.")),
            Map.entry("Empty Catch", note(
                    "Exception handling",
                    "An empty catch hides failures and makes debugging hard.",
                    "Log the error or handle it properly.")),
            Map.entry("Magic Number", note(
                    "Named constants",
                    "Unnamed numbers hide business meaning.",
                    "private static final int MAX_RETRIES = 3;")),
            Map.entry("Long Method", note(
                    "Single Responsibility",
                    "Long methods usually do more than one job.",
                    "Split into smaller methods with clear names.")),
            Map.entry("System Out", note(
                    "Logging",
                    "System.out is fine for demos, not for real applications.",
                    "Use a logger instead of println.")),
            Map.entry("Missing Package", note(
                    "Packages",
                    "Without a package, organization and naming are weaker.",
                    "package com.example.app;")),
            Map.entry("Unused Import", note(
                    "Clean imports",
                    "Unused imports clutter the file and can slow compilation or confuse readers.",
                    "Remove unused import statements.")),
            Map.entry("String Comparison", note(
                    "Value equality",
                    "Using == or != compares object references instead of string content.",
                    "if (\"admin\".equals(role)) { ... }")),
            Map.entry("Parse Error", note(
                    "Valid syntax",
                    "Files with syntax errors cannot be parsed into an AST, so other rules cannot inspect them.",
                    "Fix the reported syntax error and re-run the scan.")),
            Map.entry("Unused Variable", note(
                    "Dead code",
                    "Variables that are written but never read waste memory and mislead readers.",
                    "Remove the variable or use its value.")),
            Map.entry("Cyclomatic Complexity", note(
                    "Cognitive load",
                    "High complexity means too many paths through one method — testing every path becomes hard.",
                    "Break the method into smaller focused methods; aim for complexity ≤ 10.")),
            Map.entry("Deep Nesting", note(
                    "Readability",
                    "Code nested more than 4 levels deep is hard to follow and test.",
                    "Extract inner blocks into helper methods or use early returns.")),
            Map.entry("Generic Catch", note(
                    "Precise error handling",
                    "Catching Exception or Throwable hides the real failure type and makes debugging harder.",
                    "Catch the specific exception that the block can actually throw.")),
            Map.entry("Unclosed Resource", note(
                    "Resource safety",
                    "Streams and connections that are not closed in a finally block or try-with-resources can leak.",
                    "try (InputStream in = new FileInputStream(f)) { … }")),
            Map.entry("Equals HashCode", note(
                    "Object contract",
                    "Java's HashMap and HashSet rely on equals() and hashCode() being consistent.",
                    "Override both together: if two objects are equal, they must share the same hash code.")),
            Map.entry("Class Length", note(
                    "Single Responsibility",
                    "Very long classes usually mix many responsibilities into one place.",
                    "Extract unrelated functionality into separate, focused classes.")),
            Map.entry("Duplicate Code", note(
                    "DRY principle",
                    "Identical code blocks in different places must be fixed in every copy when a bug is found.",
                    "Extract the shared logic into a reusable method.")),
            Map.entry("SOLID SRP", note(
                    "Single Responsibility",
                    "A class with too many public methods likely handles more than one concern.",
                    "Move unrelated methods to a dedicated class.")),
            Map.entry("SOLID OCP", note(
                    "Open / Closed",
                    "A large switch statement must be extended every time a new type is added.",
                    "Use polymorphism or a strategy map instead of a switch.")),
            Map.entry("SOLID LSP", note(
                    "Liskov Substitution",
                    "Subclasses that override methods with incompatible behaviour break callers.",
                    "Override only when the subclass satisfies the same contract as the parent.")),
            Map.entry("SOLID ISP", note(
                    "Interface Segregation",
                    "Fat interfaces force implementations to provide methods they do not need.",
                    "Split into smaller, role-specific interfaces.")),
            Map.entry("SOLID DIP", note(
                    "Dependency Inversion",
                    "Direct dependencies on concrete classes make the code hard to test and swap.",
                    "Depend on interfaces or abstract types; inject the concrete implementation."))
    );

    private RuleEducation() {
    }

    public static String forRule(String ruleName) {
        if (ruleName == null || ruleName.isBlank()) {
            return "Select an issue to see the related principle.";
        }
        String direct = NOTES.get(ruleName.trim());
        if (direct != null) {
            return direct;
        }
        return SecurityCatalog.info(ruleName)
                .map(info -> note(info.cwe() + "  \u00B7  " + info.owasp(), info.attack(), info.fix()))
                .orElse("No learning note for this rule yet.");
    }

    private static String note(String principle, String why, String example) {
        return "Principle: " + principle
                + "\nWhy: " + why
                + "\nExample: " + example;
    }
}
