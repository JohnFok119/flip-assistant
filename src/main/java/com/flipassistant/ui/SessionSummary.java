package com.flipassistant.ui;

import com.flipassistant.log.HorizonSplit;

/**
 * The Flips tab's compact session summary: session profit, gp/hr, flips made and the distance from the 227K/hr
 * benchmark. Pure values and text, no Swing, so the wording is testable.
 */
public final class SessionSummary {

    public static final SessionSummary EMPTY = new SessionSummary(0, 0, 0);

    public final long profit;
    public final int flipsMade;
    /** Time spent flipping this session, in hours. */
    public final double hours;

    public SessionSummary(long profit, int flipsMade, double hours) {
        this.profit = profit;
        this.flipsMade = flipsMade;
        this.hours = hours;
    }

    /** Profit per hour of flipping time; 0 before any time has been counted. */
    public long hourlyProfit() {
        return hours <= 0 ? 0 : (long) (profit / hours);
    }

    /** "+12.4K" or "-3K" (no gp suffix). */
    static String signed(long gp) {
        return (gp > 0 ? "+" : "") + UIUtilities.formatProfitWithoutGp(gp);
    }

    public String profitText() {
        return signed(profit) + " gp";
    }

    public String hourlyText() {
        return hours <= 0 ? "-" : signed(hourlyProfit()) + " gp/hr";
    }

    public String flipsText() {
        return Integer.toString(flipsMade);
    }

    /** "+82%" above the 227K/hr benchmark, a real minus sign below it; "-" until the session has counted time. */
    public String benchmarkText() {
        return hours <= 0 ? "-" : HorizonSplit.benchmarkText(hourlyProfit());
    }
}
