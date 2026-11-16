package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.graph.DataManager;
import com.flipassistant.ui.graph.model.Data;
import com.flipassistant.ui.graph.model.Datapoint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Pure: turns the chart data of an item (high and low series plus volumes) into the chart's candle points. */
public final class SeriesPoints {

    private SeriesPoints() {
    }

    /**
     * One point per time that has a high or a low, sorted by time. The volume of a time comes from {@code volumes}
     * (0 when none is known). A side that has no price at that time stays null.
     */
    public static List<Candles.Point> build(List<Datapoint> highs, List<Datapoint> lows, Map<Long, Long> volumes) {
        return build(highs, lows, volumes, null);
    }

    /** Same, with the buy / sell split of each time's volume ({buy, sell}) where known; null for none. */
    public static List<Candles.Point> build(List<Datapoint> highs, List<Datapoint> lows, Map<Long, Long> volumes,
                                            Map<Long, long[]> splits) {
        TreeMap<Long, Long[]> byTime = new TreeMap<>();
        if (highs != null) {
            for (Datapoint p : highs) {
                byTime.computeIfAbsent((long) p.time, t -> new Long[2])[0] = p.price;
            }
        }
        if (lows != null) {
            for (Datapoint p : lows) {
                byTime.computeIfAbsent((long) p.time, t -> new Long[2])[1] = p.price;
            }
        }
        List<Candles.Point> out = new ArrayList<>(byTime.size());
        for (Map.Entry<Long, Long[]> e : byTime.entrySet()) {
            Long v = volumes == null ? null : volumes.get(e.getKey());
            long[] sp = splits == null ? null : splits.get(e.getKey());
            if (sp != null && v != null) {
                out.add(new Candles.Point(e.getKey(), e.getValue()[0], e.getValue()[1], v, sp[0], sp[1]));
            } else {
                out.add(new Candles.Point(e.getKey(), e.getValue()[0], e.getValue()[1], v == null ? 0 : v));
            }
        }
        return out;
    }

    /** The 5 minute volumes (low plus high) by time; 1 hour volumes fill the times the 5 minute ones do not cover. */
    public static Map<Long, Long> volumeByTime(Data d) {
        Map<Long, Long> out = new HashMap<>();
        if (d == null) {
            return out;
        }
        add(out, d.volume1hTimes, d.volume1hLows, d.volume1hHighs);
        add(out, d.volume5mTimes, d.volume5mLows, d.volume5mHighs);
        return out;
    }

    /** The buy (highPriceVolume) and sell (lowPriceVolume) volumes by time, {buy, sell}; 5 minute over 1 hour. */
    public static Map<Long, long[]> splitByTime(Data d) {
        Map<Long, long[]> out = new HashMap<>();
        if (d == null) {
            return out;
        }
        addSplit(out, d.volume1hTimes, d.volume1hLows, d.volume1hHighs);
        addSplit(out, d.volume5mTimes, d.volume5mLows, d.volume5mHighs);
        return out;
    }

    private static void addSplit(Map<Long, long[]> out, int[] times, int[] lows, int[] highs) {
        if (times == null || lows == null || highs == null) {
            return;
        }
        int n = Math.min(times.length, Math.min(lows.length, highs.length));
        for (int i = 0; i < n; i++) {
            out.put((long) times[i], new long[] {highs[i], lows[i]});
        }
    }

    private static void add(Map<Long, Long> out, int[] times, int[] lows, int[] highs) {
        if (times == null || lows == null || highs == null) {
            return;
        }
        int n = Math.min(times.length, Math.min(lows.length, highs.length));
        for (int i = 0; i < n; i++) {
            out.put((long) times[i], (long) lows[i] + highs[i]);
        }
    }

    /** The chart points of a fetched series. */
    public static List<Candles.Point> of(DataManager dm) {
        if (dm == null) {
            return new ArrayList<>();
        }
        return build(dm.highDatapoints, dm.lowDatapoints, volumeByTime(dm.data), splitByTime(dm.data));
    }
}
