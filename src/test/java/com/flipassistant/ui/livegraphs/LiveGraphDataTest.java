package com.flipassistant.ui.livegraphs;

import com.flipassistant.prices.PriceStore;
import com.flipassistant.ui.graph.DataManager;
import com.flipassistant.ui.graph.model.Data;
import com.flipassistant.ui.graph.model.Datapoint;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LiveGraphDataTest {

    private static Datapoint high(int time, long price) {
        return new Datapoint(time, price, false, Datapoint.Type.FIVE_MIN_AVERAGE);
    }

    private static Datapoint low(int time, long price) {
        return new Datapoint(time, price, true, Datapoint.Type.FIVE_MIN_AVERAGE);
    }

    private static DataManager smallData() {
        Data d = new Data();
        d.itemId = 960;
        d.low1hTimes = new int[]{3600};
        d.low1hPrices = new long[]{100};
        d.high1hTimes = new int[]{3600};
        d.high1hPrices = new long[]{110};
        d.low5mTimes = new int[0];
        d.low5mPrices = new long[0];
        d.high5mTimes = new int[0];
        d.high5mPrices = new long[0];
        d.lowLatestTimes = new int[]{7000};
        d.lowLatestPrices = new long[]{101};
        d.highLatestTimes = new int[]{7000};
        d.highLatestPrices = new long[]{111};
        d.volume1hTimes = new int[]{3600};
        d.volume1hLows = new int[]{5};
        d.volume1hHighs = new int[]{6};
        d.volume5mTimes = new int[0];
        d.volume5mLows = new int[0];
        d.volume5mHighs = new int[0];
        return new DataManager(d);
    }

    @Test
    public void appendLatest_addsOnlyPointsNewerThanTheLastOne() {
        DataManager dm = smallData();
        int highs = dm.highDatapoints.size();
        int lows = dm.lowDatapoints.size();

        long lastHigh = dm.highDatapoints.get(highs - 1).time;
        long lastLow = dm.lowDatapoints.get(lows - 1).time;

        // nothing newer than what the chart already has: nothing is added
        assertFalse(LiveGraphData.appendLatest(dm, new PriceStore.Latest(111, lastHigh, 101, lastLow)));
        assertEquals(highs, dm.highDatapoints.size());

        // a newer high is added, the unchanged low is not
        assertTrue(LiveGraphData.appendLatest(dm, new PriceStore.Latest(115, lastHigh + 100, 101, lastLow)));
        assertEquals(highs + 1, dm.highDatapoints.size());
        assertEquals(lows, dm.lowDatapoints.size());
        assertEquals(115, dm.highDatapoints.get(dm.highDatapoints.size() - 1).price);

        assertFalse(LiveGraphData.appendLatest(dm, null));
    }
}
