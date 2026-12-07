<p align="center">
  <img src="docs/images/cleancheck-logo.png" alt="CleanCheck logo" width="72">
</p>

# CleanCheck — Java Static Code Analyzer

![Java](https://img.shields.io/badge/Java-21%2B-ea580c?style=flat-square)
![Rules](https://img.shields.io/badge/Rules-38-0f766e?style=flat-square)
![Tests](https://img.shields.io/badge/Tests-180%20passing-16a34a?style=flat-square)
![License](https://img.shields.io/badge/License-Academic%20%2F%20DEPI-64748b?style=flat-square)

> **Version:** 1.0.0 · **Java:** 21 (LTS) · **License:** Academic / DEPI  
> **Track:** Software Quality Assurance — Digital Egypt Pioneers Initiative (DEPI)  
> **Supervisor:** Dr. Mina S. Younan  
> **Team:** Code Titans (ONL5_SWD6_G1)  
> Nashwa Nassar (Team Lead) · Mahmoud Bakri · Ahmed Ramzy · Manar Galal

CleanCheck is an **offline-first Java code review application** with a JavaFX desktop interface, command-line and CI modes, and an optional localhost web dashboard. It parses Java source into syntax trees, applies deterministic quality and security checks, explains findings, and stores scan history in a local SQLite database. It is designed to help students and small teams understand what to fix and track whether the code improves. A regular scan only reads source files; a supported fix changes a file only after the user explicitly applies it in the GUI and the verification workflow accepts it.

CleanCheck is **not an AI model, a database-backed application analyzer, or a replacement for a full security audit**. It does not need a cloud account and does not send project source to an AI service. Its 38 built-in registered rules consist of 27 per-file quality rules, 10 security rules, and one project-wide duplicate-code rule. Parse errors are surfaced as a diagnostic too, but are not part of that 38-rule registry.

---

## Table of Contents

- [Screenshots](#screenshots)
- [What CleanCheck Is](#what-cleancheck-is)
- [How It Differs from Other Tools and AI](#how-it-differs-from-other-tools-and-ai)
- [SQLite Database and Scan History](#sqlite-database-and-scan-history)
- [Features](#features)
- [Architecture Overview](#architecture-overview)
- [UML Diagrams](#uml-diagrams)
- [Project Structure](#project-structure)
- [Dependencies](#dependencies)
- [Database Schema](#database-schema)
- [REST API & Web Server](#rest-api--web-server)
- [Quality Rules (27 per-file rules)](#quality-rules-27-per-file-rules)
- [OWASP Security Rules](#owasp-security-rules)
- [Report Formats](#report-formats)
- [How to Build](#how-to-build)
- [How to Run](#how-to-run)
- [Testing](#testing)
- [Configuration](#configuration)
- [Team](#team)

---

## Screenshots

These screenshots show the desktop app after scanning the `HospitalSystem` demo project.

### Home
![CleanCheck home screen](docs/images/screenshots/home.png)

### Dashboard and scan summary
![Dashboard with quality score and finding counts](docs/images/screenshots/dashboard.png)

### Finding details and source preview
![Issues view with a selected finding and code preview](docs/images/screenshots/issues.png)

### Security review
![Security grade and CWE and OWASP findings](docs/images/screenshots/security-review.png)

### Fix verification
![Verified fix workflow and before-and-after example](docs/images/screenshots/fix-verification.png)

---

## What CleanCheck Is

CleanCheck examines **Java source code**, without requiring the scanned project to compile first. JavaParser builds an abstract syntax tree (AST); source discovery filters and reads candidate files; the rule engine applies per-file and project-wide rules; then CleanCheck produces findings with file, line, severity, explanation, and suggested action. The UI, CLI/CI runner, and local web dashboard use the same analysis core.

The result is meant to guide a developer's review. A finding is a likely issue or a maintainability signal to inspect, not proof of a defect. Static pattern checks can miss behavior that depends on runtime data, configuration, framework wiring, multiple files, or deployment environment. Security results are preliminary review leads, not a certification that an application is secure.

### What happens during a scan

1. Choose a Java project folder.
2. CleanCheck discovers eligible `.java` files and applies configured exclusions.
3. JavaParser parses each file; parse failures are reported rather than silently treated as clean.
4. Enabled quality and security rules inspect files; the duplicate-code rule compares the project sources.
5. CleanCheck computes quality/security summaries, renders findings and reports, and saves a scan record locally when persistence is available.
6. Compare this scan with the project's baseline to see new, resolved, unchanged, or moved findings.

A normal scan is read-only. In the GUI, a supported issue-level fix can be requested separately. That flow backs up the file, applies the fix, re-analyzes and checks compilation when a JDK is available, then keeps the result or restores the backup according to verification. Not every finding has an automatic fix.

## How It Differs from Other Tools and AI

These tools serve overlapping but different jobs. The comparison below describes CleanCheck's intended role; it is not a claim that one tool is universally better.

| Option | Typical focus | How CleanCheck relates |
|---|---|---|
| **CleanCheck** | Offline Java AST checks, guided findings, local scan history/baselines, reports, and a guarded fix workflow | A compact desktop tool for learning, reviewing, and tracking Java project quality. |
| **Checkstyle** | Java formatting and coding-convention checks | CleanCheck includes some convention checks and adds maintainability, security-pattern, scoring, history, and guided-fix views. Use Checkstyle when consistent style enforcement is the main need. |
| **PMD** | Rule-based static analysis for code smells and common programming problems | Similar static-analysis category; PMD is a separate, established rule tool with its own rule set and workflows. CleanCheck emphasizes an approachable GUI, scan comparison, and its fix-verification flow. |
| **SpotBugs** | Bytecode analysis for bug patterns | Different analysis input and emphasis. CleanCheck analyzes Java source and can run before a successful build; the tools can complement each other. |
| **SonarQube** | Broader team and CI quality platform, dashboards, and integrations | CleanCheck is a smaller local application; it does not provide the same centralized team platform. SonarQube or other CI platforms may be a better fit for organization-wide governance. |
| **AI coding assistant / chat** | Contextual explanations, code generation, and interactive suggestions | AI can reason more flexibly about context and propose broader changes, but answers can vary and need review. CleanCheck applies explicit, repeatable rules and scores locally. The app has no AI integration; use AI separately if desired, and validate suggestions before changing code. |

**In short:** CleanCheck favors predictable rule-based feedback, a local workflow, and scan-to-scan progress. AI favors flexible conversation and context-sensitive suggestions. Static tools and AI can be used together: use CleanCheck to surface repeatable signals and history, then use a developer or AI assistant to investigate complex context and review any proposed change.

## SQLite Database and Scan History

The database is CleanCheck's **local memory for scan history**, not a database that CleanCheck scans inside the user's application. It stores project records, scan summaries, issue snapshots, and the selected baseline so that the app can show history, trends, and regressions after the app is closed. It does not store the target project's full source code.

- **Engine:** embedded SQLite through JDBC; no separate database server or account is required.
- **Default file:** `${user.home}/.cleancheck/database/cleancheck.db` (on Windows, under the current user's home folder, commonly `C:\Users\<name>\.cleancheck\database\cleancheck.db`).
- **Override:** start Java with `-Dcleancheck.database.path=/absolute/path/cleancheck.db` before the main class or `-jar` argument.
- **Relationships:** one project has many scans; each scan has its issue snapshot; a project can point to one active baseline scan. Foreign keys and cascading deletes maintain these relationships.
- **Stored data:** project name/path, scan date and score/count totals, plus each finding's relative file name, line, rule, severity, message, and suggestion. Treat the local DB as project metadata that may reveal paths and findings; protect or remove it as appropriate when sharing a machine.
- **Resilience/performance:** schema initialization and migration are automatic; SQLite foreign-key checks and a busy timeout are enabled, and WAL mode is requested where supported.

The baseline is a reference scan, not a copy of the source tree. New scans are compared with it to classify findings and show score changes. The schema details are in [Database Schema](#database-schema).

---

## Features

| Feature | Detail |
|---------|--------|
| **Static Analysis** | AST-based analysis via JavaParser — no compilation needed |
| **27 per-file quality rules** | Naming, complexity, encapsulation, SOLID, error handling, and more |
| **10 security rules + 1 project-wide rule** | Security checks include injection and unsafe input patterns; duplicate-code comparison runs across project files |
| **Quality Score** | Density-normalised score (0–100) with letter grade: Excellent / Good / Fair / Poor |
| **Regression Analysis** | Compares every new scan against a baseline; shows new, resolved, moved, and unchanged issues |
| **Auto-Fix Engine** | Verified, compile-checked fixes applied per-issue from the GUI (read-only CLI) |
| **History & Trend** | Full scan history stored in SQLite; trend chart in the GUI |
| **Multiple Report Formats** | HTML, JSON, CSV, SARIF 2.1 |
| **Desktop GUI** | JavaFX dark-theme application with 10+ pages |
| **Web Dashboard** | Built-in HTTP server on `127.0.0.1:8080` |
| **CI-Runner Mode** | Quality-gate integration for automated pipelines |
| **Runnable JAR** | Application and runtime dependencies are packaged together for local use |

---

## Architecture Overview

The desktop UI, command-line modes, web server, and Class Mode share the same analyzer. The analyzer discovers source files, runs the configured rules, and returns findings for scoring, reporting, and history.

```mermaid
flowchart LR
    GUI[JavaFX app] --> Coordinator[AnalysisCoordinator]
    Coordinator --> CleanCheck[CleanCheck]
    CLI[CLI] --> CleanCheck
    CI[CI runner] --> Analyzer[ProjectAnalyzer]
    Web[Local web server] --> Analyzer
    ClassMode[Class Mode] --> Analyzer
    CleanCheck --> Analyzer
    Analyzer --> Discovery[SourceDiscovery]
    Discovery --> Scanner[JavaFileScanner]
    Analyzer --> Engine[RuleEngine]
    Engine --> Rules[Quality and security rules]
    Analyzer --> Result[AnalysisResult]
    Result --> Reports[HTML, JSON, CSV, SARIF]
    CleanCheck --> History[SQLite history and baselines]
```

---

## UML Diagrams

The eight image diagrams below are taken from the project presentation. The core class and analysis sequence diagrams are updated to match the current source, including the `SourceDiscovery` layer.

### Use-case diagram

![Use-case diagram for CleanCheck](docs/images/uml/use-case.png)

### Core class diagram

```mermaid
classDiagram
    direction LR
    class CleanCheckGUI
    class AnalysisCoordinator
    class CleanCheck
    class CiRunner
    class WebServer
    class ClassMode
    class ProjectAnalyzer
    class SourceDiscovery
    class JavaFileScanner
    class RuleEngine
    class Rule
    class ProjectRule
    class AnalysisResult
    class Warning
    class QualityScore
    class SecurityScore

    CleanCheckGUI --> AnalysisCoordinator : starts desktop analysis
    AnalysisCoordinator --> CleanCheck : analyze-only run
    CleanCheck --> ProjectAnalyzer : analyzes project
    CiRunner --> ProjectAnalyzer : analyzes project
    WebServer --> ProjectAnalyzer : analyzes project
    ClassMode --> ProjectAnalyzer : analyzes student projects
    ProjectAnalyzer *-- SourceDiscovery : discovers and reads files
    SourceDiscovery *-- JavaFileScanner : scans Java files
    ProjectAnalyzer --> RuleEngine : executes rules
    RuleEngine --> Rule : per-file rules
    RuleEngine --> ProjectRule : project-wide rules
    ProjectAnalyzer --> AnalysisResult : creates
    AnalysisResult o-- Warning : contains findings
    Rule ..> Warning : produces
    ProjectRule ..> Warning : produces
    QualityScore ..> Warning : scores
    SecurityScore ..> Warning : grades security findings
```

### Rules and findings class diagram

![Rules, project-wide rules, and findings](docs/images/uml/rules-and-findings.png)

### Verified-fix class diagram

![Verified-fix components and outcomes](docs/images/uml/verified-fix-components.png)

### Persistence class diagram

![Repositories and scan comparison services](docs/images/uml/persistence-components.png)

### Analysis sequence diagram

```mermaid
sequenceDiagram
    actor User
    participant GUI as CleanCheckGUI
    participant Flow as AnalysisCoordinator
    participant App as CleanCheck
    participant Analyzer as ProjectAnalyzer
    participant Discovery as SourceDiscovery
    participant Scanner as JavaFileScanner
    participant Rules as RuleEngine
    participant Score as QualityScore

    User->>GUI: Select project and start analysis
    GUI->>Flow: startAnalysis()
    Flow->>App: execute(--analyze-only)
    App->>Analyzer: analyze(projectRoot)
    Analyzer->>Discovery: discover(root, engine)
    Discovery->>Scanner: scan(root)
    Scanner-->>Discovery: Java source paths
    Discovery-->>Analyzer: filtered source paths
    loop For each Java file
        Analyzer->>Discovery: read(file)
        Discovery->>Scanner: readFile(file)
        Scanner-->>Discovery: source text
        Discovery-->>Analyzer: source text
        Analyzer->>Rules: analyze(file, source)
        Rules-->>Analyzer: findings
    end
    Analyzer->>Rules: analyzeProject(allSources)
    Rules-->>Analyzer: project-wide findings
    Analyzer-->>App: AnalysisResult
    App->>Score: calculate(warnings, sourceLines)
    Score-->>App: quality score
    App-->>Flow: scan outcome
    Flow-->>GUI: update dashboard and review pages
```

### Safe-fix decision flow

![Backup, apply, re-analyze, compile, and keep or roll back](docs/images/uml/verified-fix-flow.png)

### Verified-fix sequence diagram

![Verified-fix sequence and rollback conditions](docs/images/uml/verified-fix-sequence.png)

### Database entity-relationship diagram

![SQLite Project, Scan, Issue, and Baseline relationships](docs/images/uml/database-erd.png)

### Scan persistence and comparison sequence

![Saving scans and comparing findings with the baseline](docs/images/uml/scan-comparison-sequence.png)

---

## Project Structure

```
CleanCheck/
├── pom.xml                          ← Maven build (Java 21, Shade plugin)
├── README.md                        ← This file
├── .gitignore
├── cleancheck.properties            ← Default rule thresholds
├── CleanCheck_API_Testing.postman_collection.json ← Local API requests and checks
│
├── dist/
│   └── cleancheck-1.0.0-all-platforms.jar   ← Ready-to-run application JAR
│
├── target/
│   └── cleancheck.jar                ← Build output used by java -jar
│
├── docs/
│   └── images/                       ← Screenshots and design diagrams
│
├── src/
│   └── main/java/com/cleancheck/
│       │
│       ├── Launcher.java            ← Shade-plugin entry point (opens JavaFX module)
│       │
│       ├── analysis/                ← Core AST primitives
│       │   ├── JavaAst.java         ← JavaParser façade (thread-local parse context)
│       │   ├── JavaSourceMask.java  ← Strips strings/comments before pattern matching
│       │   ├── Severity.java        ← Enum: INFO, WARNING, CRITICAL
│       │   ├── SourceTextIO.java    ← Reads source files from disk
│       │   └── Warning.java         ← One detected issue: file, line, rule, severity, message
│       │
│       ├── application/             ← Entry points & orchestration
│       │   ├── CleanCheck.java      ← CLI main class; runs full scan pipeline
│       │   ├── CiRunner.java        ← CI quality-gate runner (exit 1 on gate failure)
│       │   ├── WebServer.java       ← Built-in HTTP server (port 8080)
│       │   ├── ProjectAnalyzer.java ← Discovers + analyzes all .java files
│       │   ├── AnalysisResult.java  ← Immutable scan result (files, warnings, lines)
│       │   ├── AppServices.java     ← Shared service locator
│       │   ├── SourceDiscovery.java ← Walks project tree for .java files
│       │   ├── ConsoleOutput.java   ← Thread-safe output stream wrapper
│       │   └── IdeBridge.java       ← NetBeans / IDE output bridge
│       │
│       ├── config/                  ← Runtime configuration
│       │   ├── CleanCheckConfig.java  ← Thresholds: max complexity, max params, etc.
│       │   └── RuleConfig.java        ← Loads cleancheck.properties; enables/disables rules
│       │
│       ├── database/                ← SQLite persistence layer
│       │   ├── DatabaseConnection.java     ← SQLite connection setup (WAL mode where supported)
│       │   ├── DatabaseInitializer.java    ← Schema creation + migration (v1→v2)
│       │   ├── DatabaseHistoryReset.java   ← Wipes all scan history
│       │   ├── repository/
│       │   │   ├── ProjectRepository.java       ← CRUD for Project table
│       │   │   ├── ScanRepository.java          ← CRUD for Scan table + baseline management
│       │   │   ├── IssueRepository.java         ← CRUD for Issue table
│       │   │   ├── ScanHistoryRepository.java   ← Paginated scan history queries
│       │   │   ├── ScanSummaryRepository.java   ← Aggregated scan stats per project
│       │   │   └── ScanSummary.java             ← Record: scanId, date, score, counts
│       │   └── service/
│       │       ├── ScanPersistenceService.java  ← Saves a full scan (project + scan + issues)
│       │       ├── IssueComparisonService.java  ← Diffs two scans; returns new/resolved/moved
│       │       ├── ScanComparisonService.java   ← Score delta between two scans
│       │       ├── IssueLoader.java             ← Loads issues from DB for comparison
│       │       ├── IssueMatcher.java            ← Fuzzy-matches issues across scans
│       │       ├── IssueChange.java             ← Enum: NEW, RESOLVED, UNCHANGED, MOVED
│       │       └── IssueData.java               ← Lightweight issue record for DB reads
│       │
│       ├── fix/                     ← Verified auto-fix engine
│       │   ├── FixEngine.java           ← Applies line-level patches
│       │   ├── FixResult.java           ← Outcome of a fix attempt
│       │   ├── VerifiedFix.java         ← Fix + compile verification result
│       │   ├── FixVerificationService.java  ← Calls javac; confirms fix compiles
│       │   ├── CompileCheck.java        ← Thin javac wrapper
│       │   ├── SourceLineFixes.java     ← Catalogue of built-in line fixes
│       │   └── SourceFileIO.java        ← Atomic file write with rollback
│       │
│       ├── quality/                 ← Scoring & gate
│       │   ├── QualityScore.java    ← score = 100 − (penalty / (lines/100)); clamped [0,100]
│       │   ├── QualityGate.java     ← Configurable pass/fail threshold
│       │   └── SourceSize.java      ← Counts non-blank, non-comment source lines
│       │
│       ├── report/                  ← Report exporters
│       │   ├── HtmlReportGenerator.java  ← Full multi-section HTML report
│       │   ├── JsonReportExporter.java   ← JSON report
│       │   ├── CsvReportExporter.java    ← CSV export
│       │   ├── SarifReportExporter.java  ← SARIF 2.1 export
│       │   ├── ReportWriter.java         ← Orchestrates all exporters
│       │   ├── ReportFileWriter.java     ← Writes report files to disk
│       │   ├── ReportFormat.java         ← Enum: HTML, JSON, CSV, SARIF
│       │   ├── ReportOutputGuard.java    ← Prevents overwriting existing reports
│       │   ├── ReportStyles.java         ← Shared CSS/JS for HTML reports
│       │   ├── HtmlOverviewSection.java  ← Summary + score ring section
│       │   ├── HtmlRegressionSection.java ← Regression diff section
│       │   ├── IssuesSection.java        ← Per-file issues table
│       │   ├── SecuritySection.java      ← OWASP findings section
│       │   ├── QualityHistorySection.java ← Historical score chart
│       │   ├── RiskHotspotsSection.java  ← Top riskiest files
│       │   ├── FixPrioritiesSection.java ← Recommended fix order
│       │   ├── RegressionSummary.java    ← DTO for regression numbers
│       │   └── SecuritySection.java
│       │
│       ├── risk/
│       │   └── RiskHotspotService.java  ← Ranks files by weighted issue density
│       │
│       ├── rules/                   ← 27 built-in per-file quality rules + plugin support
│       │   ├── Rule.java            ← Interface: analyze(fileName, source) → List<Warning>
│       │   ├── ProjectRule.java     ← Interface: analyze(Map<file,source>) → List<Warning>
│       │   ├── RuleEngine.java      ← Loads + runs all enabled rules
│       │   ├── RuleEducation.java   ← Human-readable rule explanations
│       │   ├── IgnoreDirectives.java ← Parses `// cleancheck:ignore` comments
│       │   └── [quality rule classes] ← See Quality Rules section below
│       │
│       ├── scanner/
│       │   └── JavaFileScanner.java  ← Applies RuleEngine to a single file
│       │
│       ├── security/                ← OWASP detection rules
│       │   ├── SecurityRules.java       ← Registry; returns all()/enabled() rules
│       │   ├── SecurityRuleBase.java    ← Base class for OWASP rules
│       │   ├── SecurityAst.java         ← AST helpers for security patterns
│       │   ├── SecurityCallHelpers.java ← Detects dangerous method calls
│       │   ├── SecurityHelpers.java     ← String-literal inspection helpers
│       │   ├── SecurityCatalog.java     ← Catalogue of risky APIs
│       │   └── SecurityScore.java       ← Security-only sub-score
│       │
│       ├── classmode/               ← Single-class deep analysis mode
│       │   ├── ClassMode.java
│       │   ├── ClassReport.java
│       │   └── ClassHtmlReportExporter.java
│       │
│       └── ui/                      ← JavaFX GUI (40 classes)
│           ├── CleanCheckGUI.java       ← JavaFX Application entry point
│           ├── AppShell.java            ← Main window + sidebar navigation
│           ├── HomePage.java            ← Landing page with recent projects
│           ├── AnalyzePage.java         ← Project picker + scan launcher
│           ├── ScanResultsPage.java     ← Real-time scan progress + summary
│           ├── DashboardPage.java       ← Score ring + metrics overview
│           ├── DashboardController.java
│           ├── IssuesPage.java          ← Filterable issues table
│           ├── IssuesWorkspace.java
│           ├── SecurityReviewPage.java  ← OWASP findings list
│           ├── MetricsPage.java         ← Charts: severity breakdown, top files
│           ├── QualityHistoryPage.java  ← Historical score trend chart
│           ├── RegressionPage.java      ← New vs. resolved issues diff
│           ├── RulesPage.java           ← Catalogue of all rules + descriptions
│           ├── FixVerificationPage.java ← Per-issue fix + compile verification
│           ├── ClassModePage.java       ← Single-class deep analysis view
│           ├── AboutPage.java
│           ├── GuiTheme.java            ← Dark theme colour palette
│           ├── ScoreRing.java           ← Animated quality-score gauge
│           ├── TrendChart.java          ← Line chart for score history
│           └── [20 more UI helpers]
│
└── src/test/java/com/cleancheck/   ← JUnit 5 test sources
    ├── application/                ← Web server API tests
    ├── config/                      ← Configuration tests
    ├── database/                    ← SQLite persistence tests
    ├── fix/                        ← Verified-fix tests
    ├── quality/                    ← Score tests
    ├── report/                     ← Report-export tests
    ├── rules/                      ← Quality-rule tests
    ├── security/                   ← Security-rule tests
    └── ui/automation/              ← JavaFX desktop automation tests
```

---

## Dependencies

Defined in `pom.xml`:

| Library | Group ID | Version | Scope | Purpose |
|---------|----------|---------|-------|---------|
| **SQLite JDBC** | `org.xerial` | 3.50.3.0 | compile | Embedded database driver |
| **JavaFX Controls** | `org.openjfx` | 21.0.8 | compile | GUI widgets (Button, TableView, Chart…) |
| **JavaFX FXML** | `org.openjfx` | 21.0.8 | compile | FXML loader support |
| **JavaParser** | `com.github.javaparser` | 3.28.2 | compile | AST parsing for Java source files |
| **JUnit 5 (Jupiter)** | `org.junit.jupiter` | 5.11.4 | **test** | Unit & integration testing |

### Build Plugins

| Plugin | Version | Purpose |
|--------|---------|---------|
| `maven-compiler-plugin` | 3.15.0 | Compiles to Java 21 bytecode |
| `maven-surefire-plugin` | 3.5.2 | Runs JUnit 5 tests |
| `maven-shade-plugin` | 3.6.0 | Produces single runnable uber-JAR |
| `exec-maven-plugin` | 3.5.1 | `mvn exec:java` support |
| `javafx-maven-plugin` | 0.0.8 | `mvn javafx:run` for the GUI |

### Cross-Platform Profile

Run `mvn -Pall-platforms package` to include JavaFX native libraries for:
**Windows · Linux · macOS (x64) · macOS (Apple Silicon)**

---

## Database Schema

CleanCheck uses an embedded **SQLite** database stored at `~/.cleancheck/database/cleancheck.db` (auto-created on first run). Schema version: **2** (auto-migrated).

```
┌─────────────────────────────────────────────────────────────┐
│  Project                                                    │
│  ─────────────────────────────────────────────────          │
│  ProjectId   INTEGER PRIMARY KEY AUTOINCREMENT              │
│  ProjectName TEXT    NOT NULL                               │
│  ProjectPath TEXT    NOT NULL  ← UNIQUE index               │
│  CreatedAt   TEXT    NOT NULL                               │
└──────────────────────────┬──────────────────────────────────┘
                           │ 1 : N (ON DELETE CASCADE)
┌──────────────────────────▼──────────────────────────────────┐
│  Scan                                                       │
│  ─────────────────────────────────────────────────          │
│  ScanId        INTEGER PRIMARY KEY AUTOINCREMENT            │
│  ProjectId     INTEGER NOT NULL  → Project.ProjectId        │
│  ScanDate      TEXT    NOT NULL                             │
│  QualityScore  INTEGER NOT NULL  CHECK (0..100)             │
│  TotalIssues   INTEGER NOT NULL  CHECK (>= 0)               │
│  CriticalCount INTEGER NOT NULL  CHECK (>= 0)               │
│  WarningCount  INTEGER NOT NULL  CHECK (>= 0)               │
│  InfoCount     INTEGER NOT NULL  CHECK (>= 0)               │
└──────────────────────────┬──────────────────────────────────┘
                           │ 1 : N (ON DELETE CASCADE)
┌──────────────────────────▼──────────────────────────────────┐
│  Issue                                                      │
│  ─────────────────────────────────────────────────          │
│  IssueId     INTEGER PRIMARY KEY AUTOINCREMENT              │
│  ScanId      INTEGER NOT NULL  → Scan.ScanId                │
│  FileName    TEXT    NOT NULL                               │
│  LineNumber  INTEGER NOT NULL  CHECK (>= 0)                 │
│  RuleName    TEXT    NOT NULL                               │
│  Severity    TEXT    NOT NULL  CHECK IN ('INFO','WARNING','CRITICAL') │
│  Message     TEXT    NOT NULL                               │
│  Suggestion  TEXT    NOT NULL                               │
└─────────────────────────────────────────────────────────────┘

┌─────────────────────────────────────────────────────────────┐
│  Baseline                      (1 active baseline / project)│
│  ─────────────────────────────────────────────────          │
│  BaselineId INTEGER PRIMARY KEY AUTOINCREMENT               │
│  ProjectId  INTEGER NOT NULL UNIQUE → Project.ProjectId     │
│  ScanId     INTEGER NOT NULL        → Scan.ScanId           │
│  CreatedAt  TEXT    NOT NULL                                │
└─────────────────────────────────────────────────────────────┘
```

**Indexes (v2 migration):**

| Index | Columns | Purpose |
|-------|---------|---------|
| `ux_project_path` | `Project(ProjectPath)` UNIQUE | Prevents duplicate project entries |
| `ix_scan_project_id` | `Scan(ProjectId, ScanId DESC)` | Fast latest-scan lookups |
| `ix_issue_scan_id` | `Issue(ScanId)` | Fast issue retrieval per scan |
| `ix_issue_scan_rule_file` | `Issue(ScanId, RuleName, FileName)` | Regression comparison queries |
| `ix_scan_project_date` | `Scan(ProjectId, ScanDate)` | History page filtering |

---

## REST API & Web Server

The built-in HTTP server binds **exclusively** to `127.0.0.1` (localhost only — not reachable from other machines). It is started by passing a project path and optional port.

**Default port:** `8080`

### Endpoints

| Method | Path | Description | Response |
|--------|------|-------------|----------|
| `GET` | `/` | HTML home page with project info and quick links | `text/html` |
| `GET` | `/api/v1/health` | Health check | `{"status":"UP"}` |
| `GET` | `/api/v1/scan` | Triggers a full project analysis and returns JSON results | `application/json` |
| `POST` | `/api/v1/scans` | Runs a scan of the configured project and saves the result to local SQLite | `201` with the saved scan and its ID |
| `GET` | `/api/v1/scans/{scanId}` | Reads a saved scan, including findings | `application/json`; `400` for an invalid ID, `404` if missing |
| `GET` | `/api/v1/projects/{projectId}/scans` | Lists saved scans for a project, newest first | `application/json`; `400` for an invalid ID, `404` if missing |
| `GET` | `/api/v1/projects/{projectId}/baseline` | Reads the project's selected baseline (may be `null`) | `application/json` |
| `PUT` | `/api/v1/projects/{projectId}/baseline` | Sets the baseline; JSON body: `{"scanId": 20}` | `application/json`; updates local SQLite |
| `GET` | `/api/v1/scans/compare/{previousScanId}/{currentScanId}` | Compares two saved scans and reports new, resolved, moved, and unchanged findings | `application/json` |
| `GET` | `/dashboard` | Renders the full HTML analysis report | `text/html` |

The server accepts `POST` only on `/api/v1/scans`, and `PUT` only on the project baseline route. Other unsupported methods return `405 Method Not Allowed`. It rejects non-local `Host` headers and binds only to `127.0.0.1`.

### Thread Pool

4 daemon worker threads with a 32-request queue; excess requests run in the caller thread (CallerRunsPolicy).

### Start the Web Server

```bash
mvn exec:java -Dexec.mainClass=com.cleancheck.application.WebServer "-Dexec.args=/path/to/your/java/project 8080"
``` 

Replace the sample path with the Java project folder to scan. Omit `8080` to use the default port. Start the command from the CleanCheck project folder.

---

## Quality Rules (27 per-file rules)

| # | Rule Class | Description | Default Severity |
|---|------------|-------------|-----------------|
| 1 | `EncapsulationRule` | Public fields without getters/setters | WARNING |
| 2 | `EmptyMethodRule` | Methods with empty or comment-only bodies | WARNING |
| 3 | `EmptyIfRule` | `if` blocks with no statements | WARNING |
| 4 | `EmptyWhileRule` | `while` loops with empty bodies | WARNING |
| 5 | `EmptyCatchRule` | `catch` blocks that swallow exceptions silently | CRITICAL |
| 6 | `InfiniteLoopRule` | Loops with no reachable exit condition | CRITICAL |
| 7 | `TooManyParametersRule` | Methods exceeding the parameter threshold (built-in default: 4; bundled sample: 5) | WARNING |
| 8 | `NameConventionRule` | Classes, methods, and constants violating Java naming conventions | WARNING |
| 9 | `DataTypeRule` | Use of raw types or `Object` where generics are appropriate | WARNING |
| 10 | `MagicNumberRule` | Unexplained numeric literals (not 0, 1, or named constants) | INFO |
| 11 | `LongMethodRule` | Methods exceeding the line threshold (built-in default: 40; bundled sample: 30) | WARNING |
| 12 | `SystemOutRule` | Direct `System.out.print*` calls in production code | INFO |
| 13 | `MissingPackageRule` | Source files without a `package` declaration | WARNING |
| 14 | `UnusedImportRule` | Import statements that are never referenced | INFO |
| 15 | `UnusedVariableRule` | Local variables declared but never read | WARNING |
| 16 | `CyclomaticComplexityRule` | Methods with complexity above threshold (default: 10) | WARNING |
| 17 | `DeepNestingRule` | Code nested beyond the depth threshold (default: 4) | WARNING |
| 18 | `StringComparisonRule` | `==` / `!=` used to compare `String` objects | CRITICAL |
| 19 | `GenericCatchRule` | Catching `Exception` or `Throwable` instead of specific types | WARNING |
| 20 | `UnclosedResourceRule` | `Closeable` resources opened outside a try-with-resources | WARNING |
| 21 | `EqualsHashCodeRule` | `equals()` overridden without `hashCode()` (or vice versa) | CRITICAL |
| 22 | `ClassLengthRule` | Classes exceeding the line threshold (built-in default: 500; bundled sample: 300) | WARNING |
| 23 | `SolidSrpRule` | Classes with too many public methods (Single Responsibility) | WARNING |
| 24 | `SolidOcpRule` | Switch statements with many cases (Open-Closed indicator) | WARNING |
| 25 | `SolidLspRule` | Subclasses that break the Liskov Substitution Principle | WARNING |
| 26 | `SolidIspRule` | Interfaces with too many methods (Interface Segregation) | WARNING |
| 27 | `SolidDipRule` | Concrete-class dependencies instead of abstractions (DIP) | WARNING |

> These are the 27 per-file quality rules. `DuplicateCodeRule` is an additional project-wide rule, and the 10 security rules bring the built-in registry total to 38. Parse Error is a separate analysis diagnostic. Rules can be disabled or severity-overridden in `cleancheck.properties`.

---

## OWASP Security Rules

The security catalog contains 10 built-in checks. They are heuristic source-pattern checks and can produce false positives or miss context-dependent vulnerabilities. They can be individually disabled with `security.rules.disabled`; keep security findings enabled for normal reviews.

| Rule | OWASP Category | What It Detects |
|------|---------------|-----------------|
| SQL Injection | A03:2021 — Injection | Dynamically assembled SQL passed to database APIs |
| Command Injection | A03:2021 — Injection | Variable data used to build OS commands |
| Path Traversal | A01:2021 — Broken Access Control | File paths influenced by untrusted input |
| Weak Cryptography | A02:2021 — Cryptographic Failures | Broken or risky algorithms/modes such as MD5, SHA-1, DES, RC4, or ECB |
| Insecure Random | A02:2021 — Cryptographic Failures | Predictable randomness used in security-sensitive values |
| Hardcoded Secret | A07:2021 — Identification and Authentication Failures | Passwords, tokens, or keys embedded as literals |
| Disabled Certificate Check | A07:2021 — Identification and Authentication Failures | TLS certificate validation disabled or bypassed |
| XML External Entity | A05:2021 — Security Misconfiguration | XML parser configuration that may allow external entities |
| Unsafe Deserialization | A08:2021 — Software and Data Integrity Failures | Deserialization of untrusted data via Java object streams |
| Information Leak | A04:2021 — Insecure Design | Sensitive exception or error details exposed to users/logs |

---

## Report Formats

| Format | File Extension | Content |
|--------|---------------|---------|
| **HTML** | `.html` | Full interactive report: score ring, issues table, security findings, trend chart, risk hotspots, regression diff |
| **PDF** | `.pdf` | Printable A4 PDF summary and full issue listing (via OpenPDF) |
| **JSON** | `.json` | Machine-readable: project info, score, all issues with file/line/rule/severity |
| **CSV** | `.csv` | Flat spreadsheet: one row per issue |
| **SARIF 2.1** | `.sarif` | Static Analysis Results Interchange Format — importable into GitHub Code Scanning, Azure DevOps, VS Code |

---

## How to Build

**Prerequisites:** Java 21+, Apache Maven 3.6+

```bash
# Standard build (current-platform JAR)
mvn clean package

# Package the runnable JAR with the configured JavaFX native libraries
mvn -Pall-platforms clean package

# Output
dist/cleancheck-1.0.0-all-platforms.jar   # pre-built cross-platform JAR
target/cleancheck.jar                      # freshly built JAR
```

---

## How to Run

### 1 · Desktop GUI (Recommended)

```bash
# Double-click the JAR, or:
java -jar dist/cleancheck-1.0.0-all-platforms.jar
```

### 2 · Command-Line Analysis

```bash
java -jar dist/cleancheck-1.0.0-all-platforms.jar /path/to/java/project
```

**Output:** Console report + HTML/JSON reports saved next to the project.

### 3 · Analysis Only (Read-Only, No Fix Attempt)

```bash
java -jar dist/cleancheck-1.0.0-all-platforms.jar /path/to/java/project --analyze-only
```

### 4 · Web Server Mode

```bash
# Run directly from the all-platforms JAR:
java -jar dist/cleancheck-1.0.0-all-platforms.jar web /path/to/java/project 8080

# Or via Maven:
mvn exec:java -Dexec.mainClass=com.cleancheck.application.WebServer "-Dexec.args=/path/to/java/project 8080"
```

Then open: `http://127.0.0.1:8080/` for the interactive CleanCheck Web UI &amp; API workspace, `/api/v1/openapi.json` for the OpenAPI 3.0.3 schema, or `/dashboard` for the HTML report.

The Postman collection in [`docs/testing/api-testing/API TEST POSTMAN/CleanCheck API.postman_collection.json`](docs/testing/api-testing/API%20TEST%20POSTMAN/CleanCheck%20API.postman_collection.json) covers smoke checks, Bearer auth, analysis, saved scan history, baselines, scan comparison, method/validation restrictions, and logout revocation.

### 5 · CI Quality-Gate Mode

```bash
java -jar dist/cleancheck-1.0.0-all-platforms.jar ci /path/to/java/project --min-score 70
# Also supported from the runnable JAR:
java -jar dist/cleancheck-1.0.0-all-platforms.jar ide /path/to/java/project
java -jar dist/cleancheck-1.0.0-all-platforms.jar classmode /path/to/submissions
java -jar dist/cleancheck-1.0.0-all-platforms.jar init /path/to/java/project
java -jar dist/cleancheck-1.0.0-all-platforms.jar --help
# Exit code 0 = gate passed | Exit code 1 = gate failed | Exit code 2 = error
```

### 6 · Maven (Development)

```bash
# Run GUI via Maven
mvn javafx:run

# Run CLI scan
mvn exec:java -Dexec.mainClass=com.cleancheck.application.CleanCheck \
              -Dexec.args="/path/to/project"

# Run tests on Windows
.\mvnw.cmd test

# Run tests on macOS/Linux
./mvnw test
```

---

## Testing

The JUnit test code is organized in packages under `src/test/java/com/cleancheck/`: `quality`, `rules`, `security`, `fix`, `config`, `report`, `database`, `application`, and `ui/automation`.

The latest full Maven run executed **180 test methods**. All 180 passed, with 0 failures, 0 errors, and 0 skipped. Running tests also generates a JaCoCo coverage report at `target/site/jacoco/index.html` (70.0% line / 71.7% instruction coverage).

Breakdown includes:
- Unit tests (`89`: rules, quality, security, fix, config, launcher, report)
- Manual-case automation (`12`: `ManualCaseAutomationTest`)
- Database integration tests (`8`: SQLite persistence & issue comparison)
- Web API tests (`19`: `WebServerApiTest`)
- Desktop GUI Automation tests (`42`: TestFX on JavaFX)
- Browser E2E Automation tests (`10`: Selenium 4 on Web Console & `/dashboard`)

In addition to the automated suite:

| Type | Result |
|------|--------|
| **Unit + Automation** | 180 / 180 Passing (128 Unit/API/DB/Manual-Auto + 42 TestFX + 10 Selenium) |
| **Manual Test Cases** | 68 / 68 Pass (`CleanCheck_Manual_Test_Cases.xlsx`) |
| **Database Verification** | 55 SQL checks on `Scan` (`CleanCheck_DataBase _ Test.docx`) + 8 Excel DB checks Pass |
| **Postman / API** | 38 Requests (6 folders, 82 `pm.test` assertions) + `WebServerApiTest` Pass |

Database and UI tests use temporary project data; they do not write to the normal user database.

Run all JUnit tests from the project root with `mvnw.cmd test` on Windows or `./mvnw test` on macOS/Linux. Run one class, for example, with `mvnw.cmd -Dtest=DatabasePersistenceTest test`.

---

## Configuration

Built-in thresholds are: method lines 40, parameters 4, complexity 10, nesting depth 4, class lines 500, duplicate statements 5, SRP public methods 12, OCP switch entries 8, and ISP methods 10. The bundled `cleancheck.properties` is a sample project configuration and overrides some of these (for example, method lines 30 and class lines 300).

Place `cleancheck.properties` in the scanned project root to configure that project's scan. You can select a different file with `-Dcleancheck.config=/path/to/file`. Missing or invalid individual values fall back to defaults.

```properties
# Disable specific rules (comma-separated, case-insensitive)
rules.disabled=System Out,Magic Number,Unused Import
security.rules.disabled=Information Leak

# Override thresholds
method.maxParameters=6
method.maxLines=40
method.maxComplexity=12
class.maxLines=400
nesting.maxDepth=5
solid.srp.maxPublicMethods=15
solid.ocp.maxSwitchEntries=8
solid.isp.maxMethods=10
duplicate.minStatements=5

# Override severity for a specific rule
severity.Empty_Method=CRITICAL
severity.System_Out=WARNING

# Exclude project-relative path globs
exclude=**/generated/**, **/*Test.java

# CI quality-gate defaults (used by CiRunner when CLI flags are omitted)
quality.gate.minScore=70
quality.gate.failOnCritical=true
```

### Suppress findings

Use the supported source comments or `@SuppressWarnings("cleancheck:...")` annotations to suppress a line, declaration, or file. The rule names are case-insensitive; a line comment can optionally list specific rule names.

```java
// cleancheck:ignore
int timeout = 3000; // suppress all findings on this line

// cleancheck:ignore Magic Number
int retries = 5;   // suppress only this rule on this line

@SuppressWarnings("cleancheck:System Out")
void logHelper() { System.out.println("ok"); }

// cleancheck:ignore-file
```

Severity overrides use names such as `severity.Magic_Number=INFO`. Standard Java `@SuppressWarnings` keys without the `cleancheck:` prefix are not interpreted as CleanCheck suppressions.

---

## New in v1.0.0 — What's Changed

| # | Feature | Detail |
|---|---------|--------|
| 1 | **Fix Confirmation Dialog** | A warning dialog now appears before any auto-fix is applied — prevents accidental modifications |
| 2 | **Multi-level Undo** | Up to 10 fix snapshots are kept per session; rollback any of the last 10 applied fixes |
| 3 | **Scan Progress Feedback** | Each file name and percentage is printed while scanning `[12%] Analysing Foo.java`) |
| 4 | **Weighted Quality Score** | OWASP findings weigh up to 4× more than style issues in the score formula |
| 5 | **Security Rule Configuration** | Selectively enable/disable checks with `security.rules.disabled` in `cleancheck.properties` |
| 6 | **Dashboard Cache** | The `/dashboard` endpoint caches scan results for 5 minutes to avoid re-scanning on every refresh |
| 7 | **Source Suppression Directives** | Suppress findings by line or file with `// cleancheck:ignore` comments |
| 8 | **CI Notifications** | `--notify-slack <url>` sends a JSON POST on gate failure; `--notify-email <addr>` logs the address for wrapper scripts |
| 9 | **PDF Report** | `--pdf <file.pdf>` exports an A4 PDF report with summary, top rules, and issue table |
| 10 | **Plugin System** | Drop rule JARs into `~/.cleancheck/plugins/` — they are loaded via `ServiceLoader<Rule>` |
| 11 | **Baseline JSON Export** | `BaselineExportService` exports the current baseline scan to a versioned JSON file |
| 12 | **Automated Tests** | 180 JUnit 5 test methods (including 42 TestFX GUI + 10 Selenium 4 Web E2E) across `src/test/java/com/cleancheck/`. |
| 13–16 | **Code quality** | Weighted rule notes, sample config file, full rule education texts, record-based `IssueData` |

### CI Usage — New Flags

```bash
# Fail the build if score drops below 70, send Slack alert, export PDF
java -cp "dist/cleancheck-1.0.0-all-platforms.jar" \
     com.cleancheck.application.CiRunner \
     /path/to/project \
     --min-score 70 \
     --notify-slack https://hooks.slack.com/services/XXXX \
     --pdf /tmp/cleancheck-report.pdf
# Exit 0 = gate passed | 1 = gate failed | 2 = error
```

### Plugin System

Place any JAR that contains a class implementing `com.cleancheck.rules.Rule`
and registered via `META-INF/services/com.cleancheck.rules.Rule` into
`~/.cleancheck/plugins/`. CleanCheck loads it automatically on startup.

```
~/.cleancheck/
└── plugins/
    └── my-company-rules.jar   ← loaded at runtime via ServiceLoader
```

### Security Rule Configuration

```properties
# In cleancheck.properties — disable specific OWASP rules
security.rules.disabled=Information Leak,Insecure Random
```

---

## Team

**Track:** Software Quality Assurance — Digital Egypt Pioneers Initiative (DEPI)

**Supervisor:** Dr. Mina S. Younan

**Team:** Code Titans (ONL5_SWD6_G1)

| Role | Name |
|------|------|
| Team Lead | Nashwa Nassar |
| Member | Mahmoud Bakri |
| Member | Ahmed Ramzy |
| Member | Manar Galal |

---

*CleanCheck — Offline-first Java static analysis for learning, reviewing, and tracking code quality.*

