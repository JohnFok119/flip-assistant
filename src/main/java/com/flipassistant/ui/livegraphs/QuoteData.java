package com.flipassistant.ui.livegraphs;

import com.flipassistant.engine.GeTax;

import java.util.ArrayList;
import java.util.List;

/** Pure numbers behind the quote panel: margin after tax and the Recent prices rows. */
public final class QuoteData {

    /** Rows of the Recent prices table. */
    public static final int RECENT_ROWS = 14;

    private QuoteData() {
    }

    /** One row of the Recent prices table; high and low may be null; highMove is +1, -1 or 0 against the older row. */
    public static final class Row {
        public final long time;
        public final Long high;
        public final Long low;
        public final long volume;
        public final int highMove;

        public Row(long time, Long high, Long low, long volume, int highMove) {
            this.time = time;
            this.high = high;
            this.low = low;
            this.volume = volume;
            this.highMove = highMove;
        }
    }

    /** Sell at high, pay tax on it, buy at low. Null when either side is missing. */
    public static Long marginAfterTax(Long high, Long low, int itemId) {
        if (high == null || low == null) {
            return null;
        }
        return high - GeTax.tax(high, itemId) - low;
    }

    /**
     * Margin per item of the player's own offer. A buy is sold later at the latest high (after tax), so it is that
     * minus the offer price. A sell is paid the offer price (after tax) against the cost of the item, the latest low
     * standing in for it. Null when a needed price is missing.
     */
    public static Long offerMargin(boolean buy, Long high, Long low, long offerPrice, int itemId) {
        if (buy) {
            return high == null ? null : high - GeTax.tax(high, itemId) - offerPrice;
        }
        return low == null ? null : offerPrice - GeTax.tax(offerPrice, itemId) - low;
    }

    /** The tax on selling at high; null when high is missing. */
    public static Long taxOn(Long high, int itemId) {
        return high == null ? null : GeTax.tax(high, itemId);
    }

    /** Return on the buy price in percent after tax; null when it can't be worked out. */
    public static Double roiPct(Long high, Long low, int itemId) {
        Long m = marginAfterTax(high, low, itemId);
        if (m == null || low <= 0) {
            return null;
        }
        return m * 100.0 / low;
    }

    /** Expected profit of an offer: margin after tax times the quantity; null when margin is unknown. */
    public static Long expectedProfit(Long margin, long quantity) {
        return margin == null ? null : margin * quantity;
    }

    /** The last {@code max} points, newest first, each with the direction of its high against the older point. */
    public static List<Row> recent(List<Candles.Point> points, int max) {
        List<Row> out = new ArrayList<>();
        if (points == null) {
            return out;
        }
        int n = points.size();
        for (int i = n - 1; i >= 0 && out.size() < max; i--) {
            Candles.Point p = points.get(i);
            int move = 0;
            if (i > 0 && p.avgHigh != null && points.get(i - 1).avgHigh != null) {
                move = Long.compare(p.avgHigh, points.get(i - 1).avgHigh);
            }
            out.add(new Row(p.time, p.avgHigh, p.avgLow, p.volume, move));
        }
        return out;
    }

    /** Volume of the last 12 five-minute points (one hour). */
    public static long volumeLastHour(List<Candles.Point> fiveMinutePoints) {
        if (fiveMinutePoints == null) {
            return 0;
        }
        long sum = 0;
        for (int i = Math.max(0, fiveMinutePoints.size() - 12); i < fiveMinutePoints.size(); i++) {
            sum += fiveMinutePoints.get(i).volume;
        }
        return sum;
    }

    /** Open, high, low and close of the visible points from the mid line; null when there is none. */
    public static long[] ohlc(List<Candles.Point> points) {
        long open = 0;
        long close = 0;
        long high = Long.MIN_VALUE;
        long low = Long.MAX_VALUE;
        boolean any = false;
        for (Candles.Point p : points) {
            Long mid = mid(p);
            if (mid == null) {
                continue;
            }
            if (!any) {
                open = mid;
                any = true;
            }
            close = mid;
            high = Math.max(high, mid);
            low = Math.min(low, mid);
        }
        return any ? new long[] {open, high, low, close} : null;
    }

    private static Long mid(Candles.Point p) {
        if (p.avgHigh == null && p.avgLow == null) {
            return null;
        }
        if (p.avgHigh == null) {
            return p.avgLow;
        }
        if (p.avgLow == null) {
            return p.avgHigh;
        }
        return Math.round((p.avgHigh + p.avgLow) / 2.0);
    }
}
