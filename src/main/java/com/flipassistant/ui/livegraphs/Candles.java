package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure OHLC candle maths for the Live graphs charts. Candles come from ONE price line, the mid of each Wiki
 * timeseries point, never from the high-low spread (the spread is nearly constant, so every candle would look the same).
 */
public final class Candles {

    private Candles() {
    }

    /** One Wiki timeseries point; a null price means that side had no trades. */
    public static final class Point {
        public final long time;
        public final Long avgHigh;
        public final Long avgLow;
        public final long volume;
        /** highPriceVolume (instant buys); -1 when the split is not known. */
        public final long buyVolume;
        /** lowPriceVolume (instant sells); -1 when the split is not known. */
        public final long sellVolume;

        /** @param volume highPriceVolume + lowPriceVolume of the point; the buy / sell split is unknown */
        public Point(long time, Long avgHigh, Long avgLow, long volume) {
            this(time, avgHigh, avgLow, volume, -1, -1);
        }

        /** With the split: buyVolume is highPriceVolume, sellVolume is lowPriceVolume (both -1 when unknown). */
        public Point(long time, Long avgHigh, Long avgLow, long volume, long buyVolume, long sellVolume) {
            this.time = time;
            this.avgHigh = avgHigh;
            this.avgLow = avgLow;
            this.volume = volume;
            this.buyVolume = buyVolume;
            this.sellVolume = sellVolume;
        }

        /** True when the buy and sell volumes are known and add up to the volume. */
        public boolean hasSplit() {
            return buyVolume >= 0 && sellVolume >= 0 && buyVolume + sellVolume == volume;
        }

        /** The mid price, or null when both sides are null. A null side uses the other side. */
        Double mid() {
            if (avgHigh == null && avgLow == null) {
                return null;
            }
            if (avgHigh == null) {
                return avgLow.doubleValue();
            }
            if (avgLow == null) {
                return avgHigh.doubleValue();
            }
            return (avgHigh + avgLow) / 2.0;
        }
    }

    /** One candle; time is the start of its bucket in epoch seconds. */
    public static final class Candle {
        public final long time;
        public final double open;
        public final double high;
        public final double low;
        public final double close;
        public final long volume;
        /** Instant-buy part of the volume; -1 when any point of the candle has no split. */
        public final long buyVolume;
        /** Instant-sell part of the volume; -1 when any point of the candle has no split. */
        public final long sellVolume;

        public Candle(long time, double open, double high, double low, double close, long volume) {
            this(time, open, high, low, close, volume, -1, -1);
        }

        public Candle(long time, double open, double high, double low, double close, long volume, long buyVolume,
                      long sellVolume) {
            this.time = time;
            this.open = open;
            this.high = high;
            this.low = low;
            this.close = close;
            this.volume = volume;
            this.buyVolume = buyVolume;
            this.sellVolume = sellVolume;
        }

        public boolean hasSplit() {
            return buyVolume >= 0 && sellVolume >= 0 && buyVolume + sellVolume == volume;
        }

        public boolean isUp() {
            return close >= open;
        }
    }

    /** Seconds per candle: 1h 5 min, 6h 15 min, 24h 1 h, 7d 4 h. */
    public static int candleSeconds(Range range) {
        switch (range) {
            case HOUR_1:
                return 5 * 60;
            case HOURS_6:
                return 15 * 60;
            case HOURS_24:
                return 60 * 60;
            default:
                return 4 * 60 * 60;
        }
    }

    /**
     * Builds candles from points sorted by time. Open is the previous candle's close (the first candle uses its first
     * point's mid); close is the last point's mid; high and low are the highest and lowest mid in the bucket; volume is
     * the sum. Points with both sides null are skipped; empty buckets make no candle.
     */
    public static List<Candle> build(List<Point> points, int candleSeconds) {
        List<Candle> out = new ArrayList<>();
        long bucket = 0;
        double open = 0, high = 0, low = 0, close = 0, prevClose = 0;
        long volume = 0;
        long buyVol = 0;
        long sellVol = 0;
        boolean split = true;
        boolean has = false;
        boolean first = true;
        for (Point p : points) {
            Double mid = p.mid();
            if (mid == null) {
                continue;
            }
            long b = Math.floorDiv(p.time, (long) candleSeconds) * candleSeconds;
            if (has && b != bucket) {
                out.add(new Candle(bucket, open, high, low, close, volume, split ? buyVol : -1, split ? sellVol : -1));
                prevClose = close;
                first = false;
                has = false;
            }
            if (!has) {
                bucket = b;
                open = first ? mid : prevClose;
                high = Math.max(open, mid);
                low = Math.min(open, mid);
                volume = 0;
                buyVol = 0;
                sellVol = 0;
                split = true;
                has = true;
            }
            high = Math.max(high, mid);
            low = Math.min(low, mid);
            close = mid;
            volume += p.volume;
            if (p.volume > 0 && !p.hasSplit()) {
                split = false;
            } else if (p.volume > 0) {
                buyVol += p.buyVolume;
                sellVol += p.sellVolume;
            }
        }
        if (has) {
            out.add(new Candle(bucket, open, high, low, close, volume, split ? buyVol : -1, split ? sellVol : -1));
        }
        return out;
    }

    /**
     * Up to count evenly spread "nice" axis label values inside [lo, hi], lowest first. The step rounds up to 1, 2 or
     * 5 times a power of ten so labels read cleanly. A flat range gives its single value.
     */
    public static List<Long> axisValues(double lo, double hi, int count) {
        List<Long> out = new ArrayList<>();
        if (count < 2 || hi < lo) {
            return out;
        }
        double span = hi - lo;
        if (span <= 0) {
            out.add(Math.round(lo));
            return out;
        }
        double raw = span / (count + 1);
        double pow = Math.pow(10, Math.floor(Math.log10(Math.max(raw, 1e-9))));
        double f = raw / pow;
        double step = Math.max(1, (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * pow);
        List<Long> all = new ArrayList<>();
        for (double v = Math.ceil(lo / step) * step; v <= hi + 1e-9; v += step) {
            all.add(Math.round(v));
        }
        if (all.size() <= count) {
            return all;
        }
        for (int i = 0; i < count; i++) {
            out.add(all.get(Math.round(i * (all.size() - 1) / (float) (count - 1))));
        }
        return out;
    }
}
