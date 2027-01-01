package com.flipassistant.ui.livegraphs;

import java.util.*;

/** Pure helpers behind the shared Live graphs chart: the visible window, the price bounds, the mapping and labels. */
public final class ChartMath {

    private ChartMath() {
    }

    /** The points inside the last rangeSeconds before the newest point, in order. */
    public static List<Candles.Point> window(List<Candles.Point> points, long rangeSeconds) {
        List<Candles.Point> out = new ArrayList<>();
        if (points == null || points.isEmpty()) {
            return out;
        }
        long from = points.get(points.size() - 1).time - rangeSeconds;
        for (Candles.Point p : points) {
            if (p.time >= from) {
                out.add(p);
            }
        }
        return out;
    }

    /** Seconds per line point, smallest first. */
    private static final int[] LINE_STEPS = {300, 900, 1800, 3600, 7200, 14400};

    /**
     * The seconds each line point covers so points sit at least minGap pixels apart, but with 24 points or more where
     * the steps allow it. 7 days start at an hour.
     */
    static int lineStep(Range range, int width, int minGap) {
        for (int step : LINE_STEPS) {
            int count = range.seconds / step;
            if ((range != Range.DAYS_7 || step >= 3600) && (count * minGap <= width || count <= 24)) {
                return step;
            }
        }
        return LINE_STEPS[LINE_STEPS.length - 1];
    }

    /**
     * One side's line as {time, price}: the average of every step seconds, weighted by that side's volume, so hourly
     * and 5 minute prices are spread evenly. Times without a price on this side are left out, never filled from the
     * other side. The newest price is not averaged: it is the exact last point. A step that has only just begun counts
     * with the one before it, so the line does not end in a hook.
     */
    static List<double[]> line(List<Candles.Point> points, boolean high, int step) {
        List<Candles.Point> side = new ArrayList<>();
        for (Candles.Point p : points) {
            if ((high ? p.avgHigh : p.avgLow) != null) {
                side.add(p);
            }
        }
        List<double[]> out = new ArrayList<>();
        if (side.isEmpty()) {
            return out;
        }
        Candles.Point newest = side.remove(side.size() - 1);
        boolean averaged = step > LINE_STEPS[0];
        long lastBucket = Math.floorDiv(newest.time, (long) step);
        if (averaged && newest.time - lastBucket * step < step / 2) {
            lastBucket--;
        }
        double sum = 0;
        double weight = 0;
        for (int i = 0; i < side.size(); i++) {
            Candles.Point p = side.get(i);
            double w = Math.max(1, high ? p.buyVolume : p.sellVolume);
            sum += (high ? p.avgHigh : p.avgLow) * w;
            weight += w;
            long bucket = Math.min(lastBucket, Math.floorDiv(p.time, (long) step));
            if (i == side.size() - 1 || Math.min(lastBucket, Math.floorDiv(side.get(i + 1).time, (long) step)) != bucket) {
                // the middle of the 5 minute times it covers
                long end = averaged && bucket == lastBucket ? newest.time : (bucket + 1) * step - LINE_STEPS[0];
                out.add(new double[]{Math.max(side.get(0).time, (bucket * step + end) / 2), sum / weight});
                sum = 0;
                weight = 0;
            }
        }
        out.add(new double[]{newest.time, high ? newest.avgHigh : newest.avgLow});
        return out;
    }

    /**
     * The lowest and highest price the chart must show: every candle's wicks (or, when candles is null, both lines)
     * plus the extra prices (the offer line). Padded by 6% so nothing touches the edge. Null when there is no price.
     */
    static double[] bounds(List<Candles.Candle> candles, List<double[]> highs, List<double[]> lows, long... extra) {
        double lo = Double.MAX_VALUE;
        double hi = -Double.MAX_VALUE;
        if (candles != null) {
            for (Candles.Candle c : candles) {
                lo = Math.min(lo, c.low);
                hi = Math.max(hi, c.high);
            }
        } else {
            for (List<double[]> line : Arrays.asList(highs, lows)) {
                for (double[] p : line) {
                    lo = Math.min(lo, p[1]);
                    hi = Math.max(hi, p[1]);
                }
            }
        }
        for (long e : extra) {
            if (e > 0) {
                lo = Math.min(lo, e);
                hi = Math.max(hi, e);
            }
        }
        if (lo > hi) {
            return null;
        }
        double pad = Math.max((hi - lo) * 0.06, hi * 0.002);
        if (pad <= 0) {
            pad = 1;
        }
        return new double[]{Math.max(0, lo - pad), hi + pad};
    }

    /** The y pixel of a price in a plot of the given top and height; the highest price is at the top. */
    public static int yFor(double price, double lo, double hi, int top, int height) {
        if (hi <= lo) {
            return top + height / 2;
        }
        return top + (int) Math.round((hi - price) / (hi - lo) * height);
    }

    /** The x pixel of a time inside [from, to] in a plot of the given left and width. */
    public static int xFor(long time, long from, long to, int left, int width) {
        if (to <= from) {
            return left + width / 2;
        }
        return left + (int) Math.round((time - from) / (double) (to - from) * width);
    }

    /** The index of the item whose x is closest to mouseX, or -1 for none. */
    public static int nearestIndex(int[] xs, int mouseX) {
        int best = -1;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < xs.length; i++) {
            int d = Math.abs(xs[i] - mouseX);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    /** The boxed offer label: side, remaining quantity and price, such as "BUY 3,106 @ 144". */
    public static String offerLabel(String side, long remaining, long price) {
        return String.format(Locale.US, "%s %,d @ %,d", side, remaining, price);
    }

    /** The label of a SUGGESTED line, which has no remaining quantity: "SUGGESTED 144". */
    public static String suggestedLabel(long price) {
        return String.format(Locale.US, "SUGGESTED %,d", price);
    }
}
