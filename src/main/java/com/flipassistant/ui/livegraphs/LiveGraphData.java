package com.flipassistant.ui.livegraphs;

import com.flipassistant.prices.PriceStore;
import com.flipassistant.ui.graph.DataManager;
import com.flipassistant.ui.graph.model.Datapoint;

import java.util.List;

/** Pure helpers on the chart data of a Live graphs card: adds the live latest point. */
public final class LiveGraphData {

    private LiveGraphData() {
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
}
