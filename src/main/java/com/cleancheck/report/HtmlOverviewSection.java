package com.cleancheck.report;

/**
 * Current quality overview cards for the HTML report.
 */
final class HtmlOverviewSection {

    private HtmlOverviewSection() {
    }

    static void append(StringBuilder html, int criticalCount, int warningCount, int infoCount,
            int totalIssues, int finalScore) {
        html.append("""
                <section class="section">
                    <h2>
                        Current Quality Overview
                    </h2>
                    <div class="cards">
                        <div class="card">
                            <div class="card-title">
                                Critical
                            </div>
                            <div class="card-value critical">
                """);
        html.append(criticalCount);
        html.append("""
                            </div>
                        </div>
                        <div class="card">
                            <div class="card-title">
                                Warnings
                            </div>
                            <div class="card-value warning">
                """);
        html.append(warningCount);
        html.append("""
                            </div>
                        </div>
                        <div class="card">
                            <div class="card-title">
                                Info
                            </div>
                            <div class="card-value info">
                """);
        html.append(infoCount);
        html.append("""
                            </div>
                        </div>
                        <div class="card">
                            <div class="card-title">
                                Total Issues
                            </div>
                            <div class="card-value">
                """);
        html.append(totalIssues);
        html.append("""
                            </div>
                        </div>
                        <div class="card">
                            <div class="card-title">
                                Quality Score
                            </div>
                            <div class="score">
                """);
        html.append(finalScore);
        html.append("""
                                / 100
                            </div>
                        </div>
                    </div>
                </section>
                """);
    }
}
