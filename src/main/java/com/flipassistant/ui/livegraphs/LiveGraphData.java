package com.flipassistant.ui.livegraphs;

import com.flipassistant.prices.PriceStore;
import com.flipassistant.ui.graph.DataManager;
import com.flipassistant.ui.graph.model.Datapoint;

import java.util.List;

/** Pure helpers on the chart data of a Live graphs card: the change over a range and the live latest point. */
public final class LiveGraphData {

    private LiveGraphData() {
    }

    /**
     * How much the price moved over a range, as a fraction (0.05 is +5%): the middle of the latest high and low
     * against the middle of the first high and low at or after fromSec. Null when there is no price in the range.
     */
    public static Double changeFraction(List<Datapoint> highs, List<Datapoint> lows, long fromSec) {
        Datapoint firstHigh = firstAtOrAfter(highs, fromSec);
        Datapoint firstLow = firstAtOrAfter(lows, fromSec);
        if (firstHigh == null && firstLow == null) {
            return null;
        }
        double start = middle(firstHigh, firstLow);
        double end = middle(last(highs), last(lows));
        if (start <= 0 || end <= 0) {
            return null;
        }
        return (end - start) / start;
    }

    /**
     * Adds the newest /latest high and low to the chart data when they are newer than the last point already
     * there, so a card moves between its 60 s series fetches.
     *
     * @return true when a point was added
     */
    public static boolean appendLatest(DataManager dm, PriceStore.Latest latest) {
        if (dm == null || latest == null) {
            return false;
        }
        boolean changed = false;
        if (latest.high != null && latest.highTime != null && newer(dm.highDatapoints, latest.highTime)) {
            dm.highDatapoints.add(new Datapoint((int) (long) latest.highTime, latest.high, false, Datapoint.Type.INSTA_SELL_BUY));
            changed = true;
        }
        if (latest.low != null && latest.lowTime != null && newer(dm.lowDatapoints, latest.lowTime)) {
            dm.lowDatapoints.add(new Datapoint((int) (long) latest.lowTime, latest.low, true, Datapoint.Type.INSTA_SELL_BUY));
            changed = true;
        }
        return changed;
    }

    private static boolean newer(List<Datapoint> series, long time) {
        return series.isEmpty() || series.get(series.size() - 1).time < time;
    }

    private static Datapoint firstAtOrAfter(List<Datapoint> series, long fromSec) {
        for (Datapoint p : series) {
            if (p.time >= fromSec) {
                return p;
            }
        }
        return null;
    }

    private static Datapoint last(List<Datapoint> series) {
        return series.isEmpty() ? null : series.get(series.size() - 1);
    }

    private static double middle(Datapoint high, Datapoint low) {
        if (high != null && low != null) {
            return (high.price + low.price) / 2.0;
        }
        return high != null ? high.price : low != null ? low.price : 0;
    }
}
