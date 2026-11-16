package com.flipassistant.ui.livegraphs;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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

    /**
     * The lowest and highest price the chart must show: every candle's wicks (or every point's two sides in line mode)
     * plus the extra prices (the offer line). Padded by 6% so nothing touches the edge. Null when there is no price.
     */
    public static double[] bounds(List<Candles.Candle> candles, List<Candles.Point> points, boolean candleMode,
                                  long... extra) {
        double lo = Double.MAX_VALUE;
        double hi = -Double.MAX_VALUE;
        if (candleMode) {
            for (Candles.Candle c : candles) {
                lo = Math.min(lo, c.low);
                hi = Math.max(hi, c.high);
            }
        } else {
            for (Candles.Point p : points) {
                for (Long v : new Long[]{p.avgHigh, p.avgLow}) {
                    if (v != null) {
                        lo = Math.min(lo, v);
                        hi = Math.max(hi, v);
                    }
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
