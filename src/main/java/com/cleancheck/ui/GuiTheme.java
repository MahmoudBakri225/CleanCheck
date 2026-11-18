package com.cleancheck.ui;

/** Theme aligned to the Figma mockups (light blue SaaS look). */
public final class GuiTheme {

    public static final String BG = "-cc-bg";
    public static final String CARD = "-cc-card";
    public static final String SIDEBAR_BG = "-cc-sidebar";
    public static final String TEXT = "-cc-text";
    public static final String MUTED = "-cc-muted";
    public static final String BORDER = "-cc-border";
    public static final String PRIMARY = "-cc-primary";
    public static final String PRIMARY_SOFT = "-cc-primary-soft";
    public static final String TINT_CRITICAL = "-cc-tint-critical";
    public static final String TINT_CRITICAL_BORDER = "-cc-tint-critical-border";
    public static final String TINT_WARNING = "-cc-tint-warning";
    public static final String TINT_WARNING_BORDER = "-cc-tint-warning-border";
    public static final String TINT_INFO = "-cc-tint-info";
    public static final String TINT_INFO_BORDER = "-cc-tint-info-border";

    public static final String HEADER_BG = "#0B1020";
    public static final String CRITICAL = "#EF4444";
    public static final String WARNING = "#F59E0B";
    public static final String INFO = "#3B82F6";
    public static final String SUCCESS = "#22C55E";
    public static final String ACCENT = "#4F46E5";

    private static final String LIGHT_VARIABLES
            = "-cc-bg: #F3F5FA;"
            + "-cc-card: #FFFFFF;"
            + "-cc-sidebar: #0E1426;"
            + "-cc-text: #0F172A;"
            + "-cc-muted: #667085;"
            + "-cc-border: #E6EAF2;"
            + "-cc-primary: #4F46E5;"
            + "-cc-primary-soft: #EEF0FF;"
            + "-cc-popup: #FFFFFF;"
            + "-cc-tint-critical: #FEF2F2;"
            + "-cc-tint-critical-border: #FECACA;"
            + "-cc-tint-warning: #FFFBEB;"
            + "-cc-tint-warning-border: #FDE68A;"
            + "-cc-tint-info: #EFF6FF;"
            + "-cc-tint-info-border: #BFDBFE;";

    /** "Aurora": deep navy with glass cards. -cc-card is a paint (soft gradient), not a flat colour. */
    private static final String DARK_VARIABLES
            = "-cc-bg: #070A17;"
            + "-cc-card: linear-gradient(to bottom right, rgba(255,255,255,0.085), rgba(255,255,255,0.035));"
            + "-cc-sidebar: #0A0F1E;"
            + "-cc-text: #E6E9F5;"
            + "-cc-muted: #8E98B8;"
            + "-cc-border: rgba(255,255,255,0.09);"
            + "-cc-primary: #818CF8;"
            + "-cc-primary-soft: rgba(99,102,241,0.22);"
            + "-cc-popup: #121A33;"
            + "-cc-tint-critical: rgba(244,63,94,0.10);"
            + "-cc-tint-critical-border: rgba(244,63,94,0.38);"
            + "-cc-tint-warning: rgba(245,158,11,0.10);"
            + "-cc-tint-warning-border: rgba(245,158,11,0.38);"
            + "-cc-tint-info: rgba(59,130,246,0.10);"
            + "-cc-tint-info-border: rgba(96,165,250,0.38);";

    /** Soft coloured glows behind the pages (indigo top-left, teal right, pink bottom). */
    private static final String AURORA_BACKGROUND
            = "-fx-background-color:"
            + " radial-gradient(center 12% 0%, radius 55%, rgba(99,102,241,0.34), rgba(99,102,241,0)),"
            + " radial-gradient(center 100% 55%, radius 45%, rgba(20,184,166,0.17), rgba(20,184,166,0)),"
            + " radial-gradient(center 45% 105%, radius 40%, rgba(236,72,153,0.13), rgba(236,72,153,0)),"
            + " -cc-bg;";

    private GuiTheme() {
    }

    public static String rootStyle(boolean dark) {
        return (dark ? DARK_VARIABLES : LIGHT_VARIABLES)
                + (dark ? AURORA_BACKGROUND : "-fx-background-color: " + BG + ";")
                + "-fx-font-family: 'Inter', 'Segoe UI', 'System';";
    }

    public static String cardStyle() {
        return "-fx-background-color: " + CARD + ";"
                + "-fx-background-radius: 18;"
                + "-fx-border-color: " + BORDER + ";"
                + "-fx-border-radius: 18;"
                + "-fx-effect: dropshadow(gaussian, rgba(8,12,40,0.22), 28, 0, 0, 10);";
    }

    public static String primaryButton() {
        return "-fx-background-color: linear-gradient(to bottom right, #6366F1, #8B5CF6);"
                + "-fx-text-fill: white;"
                + "-fx-font-weight: bold;"
                + "-fx-font-size: 13.5px;"
                + "-fx-background-radius: 12;"
                + "-fx-padding: 11 22 11 22;"
                + "-fx-cursor: hand;"
                + "-fx-effect: dropshadow(gaussian, rgba(99,102,241,0.45), 16, 0, 0, 5);";
    }

    public static String successButton() {
        return "-fx-background-color: linear-gradient(to bottom right, #22C55E, #16A34A);"
                + "-fx-text-fill: white;"
                + "-fx-font-weight: bold;"
                + "-fx-font-size: 13px;"
                + "-fx-background-radius: 12;"
                + "-fx-padding: 11 20 11 20;"
                + "-fx-cursor: hand;"
                + "-fx-effect: dropshadow(gaussian, rgba(22,163,74,0.30), 10, 0, 0, 3);";
    }

    public static String navSelected() {
        return "-fx-background-color: linear-gradient(to right, rgba(99,102,241,0.38), rgba(20,184,166,0.14));"
                + "-fx-border-color: rgba(129,140,248,0.45);"
                + "-fx-border-radius: 12;"
                + "-fx-text-fill: #FFFFFF;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 12;"
                + "-fx-padding: 11 14 11 14;"
                + "-fx-font-size: 13.5px;"
                + "-fx-cursor: hand;";
    }

    public static String navNormal() {
        return "-fx-background-color: transparent;"
                + "-fx-text-fill: #A3AEC4;"
                + "-fx-background-radius: 12;"
                + "-fx-padding: 11 14 11 14;"
                + "-fx-font-size: 13.5px;"
                + "-fx-cursor: hand;";
    }

    /** Rounded filter/search controls matching the SaaS mockup toolbar. */
    public static String filterFieldStyle() {
        return "-fx-background-color: " + CARD + ";"
                + "-fx-background-radius: 12;"
                + "-fx-border-color: " + BORDER + ";"
                + "-fx-border-radius: 12;"
                + "-fx-padding: 8 12 8 12;"
                + "-fx-font-size: 13px;";
    }

    public static String tableStyle() {
        return "-fx-background-color: transparent; -fx-border-color: transparent;";
    }

    public static String sidebarStyle() {
        return "-fx-background-color: linear-gradient(to bottom, #0F1629, #0A0F1E);"
                + "-fx-border-color: rgba(255,255,255,0.06);"
                + "-fx-border-width: 0 1 0 0;";
    }

    public static String headerStyle() {
        return "-fx-background-color: linear-gradient(to right, #080C1C, #131A3A);";
    }

    public static String statusStripStyle() {
        return "-fx-background-color: " + CARD + ";"
                + "-fx-border-color: " + BORDER + ";"
                + "-fx-border-width: 0 0 1 0;";
    }
}
