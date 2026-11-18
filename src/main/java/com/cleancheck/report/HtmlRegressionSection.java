package com.cleancheck.report;

/** Regression analysis cards for the HTML report. */
final class HtmlRegressionSection {

    private HtmlRegressionSection() {
    }

    static void append(
            StringBuilder html,
            Integer baselineScore,
            int initialScore,
            int regressionCurrentIssues,
            int regressionNew,
            int regressionResolved,
            int regressionUnchanged,
            int regressionScoreChange) {

            /*
             * =====================================================
             * REGRESSION ANALYSIS
             * =====================================================
             */
            html.append("""
                    <section class="section">
                        <h2>
                            Regression Analysis
                        </h2>
                        <p class="subtitle">
                            Comparison between baseline and current scan
                        </p>
                        <div class="cards">
                            <div class="card">
                                <div class="card-title">
                                    Baseline Score
                                </div>
                                <div class="card-value">
                    """);

            if (baselineScore != null) {

                html.append(baselineScore);
                html.append(" / 100");

            } else {

                html.append("N/A");
            }

            html.append("""
                                </div>
                            </div>
                            <div class="card">
                                <div class="card-title">
                                    Initial Score
                                </div>
                                <div class="card-value">
                    """);

            html.append(initialScore);

            html.append("""
                                    / 100
                                </div>
                            </div>
                            <div class="card">
                                <div class="card-title">
                                    Current Issues
                                </div>
                                <div class="card-value">
                    """);

            html.append(regressionCurrentIssues);

            html.append("""
                                </div>
                            </div>
                            <div class="card">
                                <div class="card-title">
                                    New Issues
                                </div>
                                <div class="card-value danger">
                    """);

            html.append(regressionNew);

            html.append("""
                                </div>
                            </div>
                            <div class="card">
                                <div class="card-title">
                                    Score Change
                                </div>
                                <div class="card-value">
                    """);

            html.append(
                    ReportFormat.formatSignedValue(
                            regressionScoreChange
                    )
            );

            html.append("""
                                </div>
                            </div>
                            <div class="card">
                                <div class="card-title">
                                    Resolved Issues
                                </div>
                                <div class="card-value success">
                    """);

            html.append(regressionResolved);

            html.append("""
                                </div>
                            </div>
                            <div class="card">
                                <div class="card-title">
                                    Unchanged Issues
                                </div>
                                <div class="card-value neutral">
                    """);

            html.append(regressionUnchanged);

            html.append("""
                                </div>
                            </div>
                        </div>
                    </section>
                    """);

        
    }
}
