package com.flipassistant.ui.graph;

import com.flipassistant.ui.graph.model.*;

import java.util.ArrayList;
import java.util.List;


public class DataManager {

    public final List<Datapoint> highDatapoints = new ArrayList<>();
    public final List<Datapoint> lowDatapoints = new ArrayList<>();
    public final Data data;

    public DataManager(Data data) {
        this.data = data;
        // here we combine the hour / 5min / latest wiki price data points into a continuous dataset where hour points
        // transition into the 5min points that transition into the latest points. So we get increasingly finer granularity.
        // We truncate the points correctly at the boundaries to ensure no overlap.
        if (data.lowLatestTimes == null) {
            return;
        }
        addPriceDatapoints(lowDatapoints, data.lowLatestTimes, data.lowLatestPrices,
                data.low5mTimes, data.low5mPrices, data.low1hTimes, data.low1hPrices, true);
        addPriceDatapoints(highDatapoints, data.highLatestTimes, data.highLatestPrices,
                data.high5mTimes, data.high5mPrices, data.high1hTimes, data.high1hPrices, false);
    }

    private void addPriceDatapoints(List<Datapoint> target,
                                    int[] latestTimes,
                                    long[] latestPrices,
                                    int[] fiveMinTimes,
                                    long[] fiveMinPrices,
                                    int[] hourTimes,
                                    long[] hourPrices,
                                    boolean isLow) {
        for (int i = 0; i < latestTimes.length; i++) {
            target.add(new Datapoint(latestTimes[i], latestPrices[i], isLow, Datapoint.Type.INSTA_SELL_BUY));
        }
        int fiveMinCut = removeBeforeNextBucket(target, Constants.FIVE_MIN_SECONDS);
        addHistoricalPoints(target, fiveMinTimes, fiveMinPrices, fiveMinCut, isLow, Datapoint.Type.FIVE_MIN_AVERAGE);

        int hourCut = removeBeforeNextBucket(target, Constants.HOUR_SECONDS);
        addHistoricalPoints(target, hourTimes, hourPrices, hourCut, isLow, Datapoint.Type.HOUR_AVERAGE);
    }

    private int removeBeforeNextBucket(List<Datapoint> target, int bucketSeconds) {
        if (target.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        int cut = bucketSeconds * (target.get(0).time / bucketSeconds) + bucketSeconds;
        target.removeIf(i -> i.time < cut);
        return cut;
    }

    private void addHistoricalPoints(List<Datapoint> target,
                                     int[] times,
                                     long[] prices,
                                     int cut,
                                     boolean isLow,
                                     Datapoint.Type type) {
        for (int i = times.length - 1; i >= 0; i--) {
            if (times[i] < cut) {
                target.add(0, new Datapoint(times[i], prices[i], isLow, type));
            }
        }
    }
}
