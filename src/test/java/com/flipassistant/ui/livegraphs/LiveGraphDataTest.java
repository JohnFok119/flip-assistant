package com.flipassistant.ui.livegraphs;

import com.flipassistant.prices.PriceStore;
import com.flipassistant.ui.graph.DataManager;
import com.flipassistant.ui.graph.model.Data;
import com.flipassistant.ui.graph.model.Datapoint;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LiveGraphDataTest {

    private static Datapoint high(int time, long price) {
        return new Datapoint(time, price, false, Datapoint.Type.FIVE_MIN_AVERAGE);
    }

    private static Datapoint low(int time, long price) {
        return new Datapoint(time, price, true, Datapoint.Type.FIVE_MIN_AVERAGE);
    }

    @Test
    public void changeFraction_comparesTheLatestMiddleWithTheFirstMiddleInTheRange() {
        List<Datapoint> highs = Arrays.asList(high(100, 90), high(1000, 110), high(2000, 121));
        List<Datapoint> lows = Arrays.asList(low(100, 70), low(1000, 90), low(2000, 99));

        // from t=900: start middle (110 + 90) / 2 = 100, end middle (121 + 99) / 2 = 110
        assertEquals(0.10, LiveGraphData.changeFraction(highs, lows, 900), 1e-9);
        // from t=0: start middle (90 + 70) / 2 = 80, end 110
        assertEquals(0.375, LiveGraphData.changeFraction(highs, lows, 0), 1e-9);
    }

    @Test
    public void changeFraction_isNegativeWhenThePriceFellAndNullWithNoPriceInTheRange() {
        List<Datapoint> highs = Arrays.asList(high(100, 200), high(200, 150));
        List<Datapoint> lows = Arrays.asList(low(100, 100), low(200, 50));

        assertEquals(-1.0 / 3.0, LiveGraphData.changeFraction(highs, lows, 0), 1e-9);
        assertNull(LiveGraphData.changeFraction(highs, lows, 5000));
        assertNull(LiveGraphData.changeFraction(new ArrayList<>(), new ArrayList<>(), 0));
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
