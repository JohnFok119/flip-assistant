package com.flipassistant.ui.livegraphs;

/** The span each range button shows. */
public enum Range {
    HOUR_1("1h", 3600),
    HOURS_6("6h", 6 * 3600),
    HOURS_24("24h", 24 * 3600),
    DAYS_7("7d", 7 * 24 * 3600);

    public final String label;
    public final int seconds;

    Range(String label, int seconds) {
        this.label = label;
        this.seconds = seconds;
    }
}
