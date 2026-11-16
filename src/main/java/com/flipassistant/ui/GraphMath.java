package com.flipassistant.ui;

import com.flipassistant.ui.graph.model.Datapoint;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The pure maths of {@link SidePanelGraph}: time and price to pixels, volume scaling, the player's own fills, and the
 * labels of a trading-app style chart (nice axis steps, compact numbers, time labels, the hover readout).
 */
public final class GraphMath {

    private GraphMath() {
    }

    /** One of the player's own fills: a buy or a sell of an item at its average price. */
    public static final class OwnFill {
        public final int itemId;
        public final boolean buy;
        public final long time;
        public final long avgPrice;
        public final long qty;

        public OwnFill(int itemId, boolean buy, long time, long avgPrice, long qty) {
            this.itemId = itemId;
            this.buy = buy;
            this.time = time;
            this.avgPrice = avgPrice;
            this.qty = qty;
        }
    }

    /** Pixel x of a time, 0 at xMin and width-1 at xMax. */
    static float xFor(long time, long xMin, long xMax, int width) {
        if (xMax <= xMin) {
            return 0f;
        }
        return (time - xMin) * (float) (width - 1) / (xMax - xMin);
    }

    /** Pixel y of a price inside a plot of the given height: yMin at the bottom (height), yMax at the top (0). */
    static float yFor(long price, long yMin, long yMax, int height) {
        if (yMax <= yMin) {
            return height;
        }
        return height - (price - yMin) * (float) height / (yMax - yMin);
    }

    /** Inverse of xFor: the time under a pixel. */
    static long timeAt(float x, long xMin, long xMax, int width) {
        if (width <= 1) {
            return xMin;
        }
        return xMin + Math.round(x * (xMax - xMin) / (double) (width - 1));
    }

    // ---------------------------------------------------------------- zoom and pan of the time window

    /** The smallest visible time window: 6 points of the finest (5 minute) series. */
    static final long MIN_VIEW_SPAN = 6 * 300L;

    /**
     * Keeps a window of the given span inside [dataStart, dataEnd]. If the window is wider than the data, its right
     * edge sits at dataEnd. Returns {start, end}.
     */
    static long[] clampWindow(long start, long span, long dataStart, long dataEnd) {
        long s = Math.max(start, dataStart);
        if (s + span > dataEnd) {
            s = dataEnd - span;
        }
        return new long[]{s, s + span};
    }

    /**
     * Zooms the window [start, end] by {@code factor} (below 1 zooms in) so the time under {@code anchor} stays at the
     * same fraction of the window. The span stays between minSpan and the whole data [dataStart, dataEnd]; the result
     * is clamped to the data. Returns {start, end}.
     */
    static long[] zoomWindow(long start, long end, long anchor, double factor, long minSpan, long dataStart, long dataEnd) {
        long span = end - start;
        long maxSpan = Math.max(minSpan, dataEnd - dataStart);
        long newSpan = Math.max(minSpan, Math.min(maxSpan, Math.round(span * factor)));
        double fraction = span <= 0 ? 1.0 : (anchor - start) / (double) span;
        long newStart = Math.round(anchor - fraction * newSpan);
        return clampWindow(newStart, newSpan, dataStart, dataEnd);
    }

    /** Moves the window by deltaSeconds, clamped to the data. Returns {start, end}. */
    static long[] panWindow(long start, long end, long deltaSeconds, long dataStart, long dataEnd) {
        return clampWindow(start + deltaSeconds, end - start, dataStart, dataEnd);
    }

    /** True when the window's right edge is at "now" (or later): such a view follows new data. */
    static boolean isPinned(long end, long now) {
        return end >= now;
    }

    /** The window after time moved on to {@code now}: a pinned one keeps its span and its right edge at now. */
    static long[] followWindow(boolean pinned, long start, long end, long now) {
        return pinned ? new long[]{now - (end - start), now} : new long[]{start, end};
    }

    // ---------------------------------------------------------------- axes and labels

    /** The price at a pixel y: the inverse of {@link #yFor}. */
    static long priceAt(float y, long yMin, long yMax, int height) {
        if (height <= 0 || yMax <= yMin) {
            return yMin;
        }
        return yMin + Math.round((height - y) * (double) (yMax - yMin) / height);
    }

    /**
     * The gridline step for a price range: a nice number (1, 2, 2.5 or 5 times a power of ten) that gives about five
     * lines inside the range. Ties go to the bigger step (fewer lines).
     */
    static long niceStep(long min, long max) {
        long range = max - min;
        if (range <= 0) {
            return 1;
        }
        long best = 1;
        int bestScore = Integer.MAX_VALUE;
        for (long base = 1; base <= range * 10 && base < 1_000_000_000_000_000L; base *= 10) {
            long[] candidates = {base, 2 * base, base >= 10 ? 25 * (base / 10) : 0, 5 * base};
            for (long step : candidates) {
                if (step <= 0) {
                    continue;
                }
                long count = Math.floorDiv(max, step) - ceilDiv(min, step) + 1;
                if (count < 2) {
                    continue;
                }
                int score = (int) Math.min(1000, Math.abs(count - 5));
                if (score <= bestScore) {
                    bestScore = score;
                    best = step;
                }
            }
        }
        return best;
    }

    /** The gridline prices inside [min, max]: the multiples of {@link #niceStep}. A flat range gives its one price. */
    static long[] niceTicks(long min, long max) {
        if (max <= min) {
            return new long[]{min};
        }
        long step = niceStep(min, max);
        List<Long> out = new ArrayList<>();
        for (long v = ceilDiv(min, step) * step; v <= max; v += step) {
            out.add(v);
        }
        long[] ticks = new long[out.size()];
        for (int i = 0; i < ticks.length; i++) {
            ticks[i] = out.get(i);
        }
        return ticks;
    }

    private static long ceilDiv(long a, long b) {
        return -Math.floorDiv(-a, b);
    }

    /** A price as short text with three significant digits: 999, 1.2K, 12.5K, 125K, 1.42M, 2.1B. */
    public static String compact(long value) {
        return compact(value, 3);
    }

    /** A price as short text with up to {@code sig} significant digits (trailing zeros dropped). */
    public static String compact(long value, int sig) {
        if (value < 0) {
            return "-" + compact(-value, sig);
        }
        if (value < 1000) {
            return Long.toString(value);
        }
        String[] units = {"K", "M", "B"};
        int unit = value >= 1_000_000_000L ? 2 : value >= 1_000_000L ? 1 : 0;
        MathContext mc = new MathContext(Math.max(1, sig), RoundingMode.HALF_UP);
        while (true) {
            BigDecimal d = BigDecimal.valueOf(value).movePointLeft(3 * (unit + 1)).round(mc);
            if (d.compareTo(BigDecimal.valueOf(1000)) >= 0 && unit < 2) {
                unit++;
                continue;
            }
            return d.stripTrailingZeros().toPlainString() + units[unit];
        }
    }

    /**
     * Labels for gridline prices, all with the same number of significant digits: at least {@code minSig}, and enough
     * for every tick to be shown exactly (1.425M needs four).
     */
    static String[] tickLabels(long[] ticks, int minSig) {
        int sig = Math.max(1, minSig);
        for (long t : ticks) {
            if (t >= 1000) {
                sig = Math.max(sig, Math.min(6, BigDecimal.valueOf(t).stripTrailingZeros().precision()));
            }
        }
        String[] labels = new String[ticks.length];
        for (int i = 0; i < ticks.length; i++) {
            labels[i] = compact(ticks[i], sig);
        }
        return labels;
    }

    /** The width of the right price axis: the widest label plus the padding. */
    static int axisWidth(int[] labelWidths, int padding) {
        int widest = 0;
        for (int w : labelWidths) {
            widest = Math.max(widest, w);
        }
        return widest + padding;
    }

    /**
     * Moves price tags (their y centres, in any order) apart so each is at least minGap from the next, inside
     * [min, max]. Returns the new ys in the order given.
     */
    static int[] spreadTags(int[] ys, int minGap, int min, int max) {
        int n = ys.length;
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Integer.compare(ys[a], ys[b]));
        int[] pos = new int[n];
        for (int k = 0; k < n; k++) {
            int y = Math.max(min, Math.min(max, ys[order[k]]));
            pos[k] = k == 0 ? y : Math.max(y, pos[k - 1] + minGap);
        }
        if (n > 0 && pos[n - 1] > max) {
            pos[n - 1] = max;
        }
        for (int k = n - 2; k >= 0; k--) {
            pos[k] = Math.min(pos[k], pos[k + 1] - minGap);
        }
        int[] out = new int[n];
        for (int k = 0; k < n; k++) {
            out[order[k]] = pos[k];
        }
        return out;
    }

    private static final int[] TIME_STEPS = {300, 600, 900, 1800, 3600, 7200, 10800, 21600, 43200, 86400, 172800};

    /**
     * The times (seconds) of the time axis labels: multiples of a round step in local time, the smallest step that
     * gives at most maxCount labels in (xMin, xMax]. offsetSeconds is the zone's offset from UTC.
     */
    static long[] timeTicks(long xMin, long xMax, int maxCount, int offsetSeconds) {
        int chosen = TIME_STEPS[TIME_STEPS.length - 1];
        for (int step : TIME_STEPS) {
            long count = Math.floorDiv(xMax + offsetSeconds, (long) step) - Math.floorDiv(xMin + offsetSeconds, (long) step);
            if (count <= maxCount) {
                chosen = step;
                break;
            }
        }
        List<Long> out = new ArrayList<>();
        long first = (Math.floorDiv(xMin + offsetSeconds, (long) chosen) + 1) * chosen - offsetSeconds;
        for (long t = first; t <= xMax; t += chosen) {
            out.add(t);
        }
        long[] ticks = new long[out.size()];
        for (int i = 0; i < ticks.length; i++) {
            ticks[i] = out.get(i);
        }
        return ticks;
    }

    /** "HH:mm" for ranges up to a day, "EEE HH:mm" for longer ones, in the given zone (local time). */
    static String timeLabel(long epochSeconds, int rangeSeconds, ZoneId zone) {
        String pattern = rangeSeconds > 24 * 3600 ? "EEE HH:mm" : "HH:mm";
        return DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).withZone(zone).format(Instant.ofEpochSecond(epochSeconds));
    }

    /** "+2.4%", "−0.8%" (a true minus sign), "0.0%". */
    static String formatChange(double fraction) {
        double pct = fraction * 100.0;
        if (Math.abs(pct) < 0.05) {
            return "0.0%";
        }
        return String.format(Locale.US, "%+.1f%%", pct).replace('-', '−');
    }

    private static String orDash(Long v, int sig) {
        return v == null ? "-" : compact(v, sig);
    }

    /** "12:35 · H 116 · L 110": the time and the high and low prices. */
    static String readoutPrices(String time, Long high, Long low) {
        return time + " · H " + orDash(high, 4) + " · L " + orDash(low, 4);
    }

    /** "Vol 1.4K buy / 3.2K sell". */
    static String readoutVolume(Long buyVolume, Long sellVolume) {
        return "Vol " + orDash(buyVolume, 3) + " buy / " + orDash(sellVolume, 3) + " sell";
    }

    /** The hover readout in one line: {@code 12:35 · H 116 · L 110 · Vol 1.4K buy / 3.2K sell}. */
    static String readout(String time, Long high, Long low, Long buyVolume, Long sellVolume) {
        return readoutPrices(time, high, low) + " · " + readoutVolume(buyVolume, sellVolume);
    }

    /**
     * The label at the left end of the player's own offer line: "Your buy 2,670 × 1,385" (price and quantity) or, when
     * the offer has partly filled, "Your buy 2,670 · 1,054/1,385" (price and filled out of total). Without a known
     * quantity it is just "Your buy 2,670". A fully filled offer shows the plain quantity.
     */
    public static String offerLabel(boolean buy, long price, int total, int filled) {
        String head = String.format(Locale.US, "Your %s %,d", buy ? "buy" : "sell", price);
        if (total <= 0) {
            return head;
        }
        if (filled > 0 && filled < total) {
            return String.format(Locale.US, "%s · %,d/%,d", head, filled, total);
        }
        return String.format(Locale.US, "%s × %,d", head, total);
    }

    /** Gap in pixels between the cursor and the floating hover box. */
    static final int HOVER_BOX_GAP = 12;
    /** How close (px) the cursor must be to one of the player's fill markers to add it to the hover box. */
    static final int FILL_PICK_RADIUS = 6;

    private static String full(Long v) {
        return v == null ? "-" : String.format(Locale.US, "%,d", v);
    }

    /**
     * The lines of the floating hover box, with full numbers: the time, "High 2,763,000", "Low 2,681,000",
     * "Vol 297 buy / 93 sell" and, when a fill marker of the player is under the cursor, "Your buy 1,054 @ 2,620,000".
     * With {@code threeLines} the high and low share one line ("H 2,763,000 · L 2,681,000") and the fill line is
     * dropped to keep the box narrow.
     */
    static List<String> hoverLines(String time, Long high, Long low, Long buyVolume, Long sellVolume, OwnFill fill,
                                   boolean threeLines) {
        List<String> lines = new ArrayList<>();
        lines.add(time);
        if (threeLines) {
            lines.add("H " + full(high) + " · L " + full(low));
        } else {
            lines.add("High " + full(high));
            lines.add("Low " + full(low));
        }
        lines.add("Vol " + full(buyVolume) + " buy / " + full(sellVolume) + " sell");
        if (fill != null && !threeLines) {
            lines.add(String.format(Locale.US, "Your %s %,d @ %,d", fill.buy ? "buy" : "sell", fill.qty, fill.avgPrice));
        }
        return lines;
    }

    /**
     * Top-left corner {x, y} of the hover box: {@link #HOVER_BOX_GAP} right of and below the cursor, flipped to the left
     * of / above it where it would leave the area (areaX, areaY, areaW, areaH), and then kept inside the area.
     */
    static int[] hoverBoxOrigin(int cursorX, int cursorY, int boxW, int boxH, int areaX, int areaY, int areaW, int areaH) {
        int x = cursorX + HOVER_BOX_GAP;
        if (x + boxW > areaX + areaW) {
            x = cursorX - HOVER_BOX_GAP - boxW;
        }
        int y = cursorY + HOVER_BOX_GAP;
        if (y + boxH > areaY + areaH) {
            y = cursorY - HOVER_BOX_GAP - boxH;
        }
        x = Math.max(areaX, Math.min(x, areaX + areaW - boxW));
        y = Math.max(areaY, Math.min(y, areaY + areaH - boxH));
        return new int[]{x, y};
    }

    /** Index of the marker (xs[i], ys[i]) nearest the cursor within {@code radius} px, or -1 if none is that close. */
    static int nearestMarker(int[] xs, int[] ys, int cursorX, int cursorY, int radius) {
        int best = -1;
        long bestDistance = (long) radius * radius;
        for (int i = 0; i < xs.length; i++) {
            long dx = xs[i] - cursorX;
            long dy = ys[i] - cursorY;
            long d = dx * dx + dy * dy;
            if (d <= bestDistance) {
                bestDistance = d;
                best = i;
            }
        }
        return best;
    }

    /** Height of a volume bar: the biggest bucket fills the whole strip. */
    static int barHeight(long volume, long maxVolume, int stripHeight) {
        if (volume <= 0 || maxVolume <= 0 || stripHeight <= 0) {
            return 0;
        }
        int h = (int) Math.round(Math.min(1.0, volume / (double) maxVolume) * stripHeight);
        return Math.max(1, h);
    }

    /** Biggest single-side volume of the buckets that overlap the visible time range, at least 1. */
    static long maxVolume(int[] times, int[] highs, int[] lows, int bucketSeconds, long xMin, long xMax) {
        long max = 1;
        if (times == null || highs == null || lows == null) {
            return max;
        }
        int n = Math.min(times.length, Math.min(highs.length, lows.length));
        for (int i = 0; i < n; i++) {
            if (times[i] + bucketSeconds >= xMin && times[i] <= xMax) {
                max = Math.max(max, Math.max(highs[i], lows[i]));
            }
        }
        return max;
    }

    /** Index of the bucket that contains the time (times[i] &lt;= t &lt; times[i] + bucket), or -1. */
    static int bucketIndexAt(int[] times, int bucketSeconds, long t) {
        if (times == null) {
            return -1;
        }
        for (int i = 0; i < times.length; i++) {
            if (t >= times[i] && t < times[i] + (long) bucketSeconds) {
                return i;
            }
        }
        return -1;
    }

    /** The datapoint closest in time to t, or null for an empty list. */
    static Datapoint nearest(List<Datapoint> series, long t) {
        Datapoint best = null;
        long bestDistance = Long.MAX_VALUE;
        for (Datapoint p : series) {
            long d = Math.abs(p.time - t);
            if (d < bestDistance) {
                bestDistance = d;
                best = p;
            }
        }
        return best;
    }

    /**
     * The "fill" lines of the suggestion log as fills: side buy or sell, average price deltaGp / deltaQty, time ts.
     * Lines that are not fills, are not valid JSON or have no quantity are skipped.
     */
    public static List<OwnFill> parseFills(List<String> logLines) {
        List<OwnFill> out = new ArrayList<>();
        if (logLines == null) {
            return out;
        }
        for (String line : logLines) {
            if (line == null || !line.contains("\"fill\"")) {
                continue;
            }
            try {
                JsonElement parsed = new JsonParser().parse(line);
                if (!parsed.isJsonObject()) {
                    continue;
                }
                JsonObject o = parsed.getAsJsonObject();
                if (!"fill".equals(text(o, "ev"))) {
                    continue;
                }
                String side = text(o, "side");
                if (!"buy".equals(side) && !"sell".equals(side)) {
                    continue;
                }
                long qty = number(o, "deltaQty");
                long gp = number(o, "deltaGp");
                long ts = number(o, "ts");
                if (qty <= 0 || gp <= 0 || ts <= 0) {
                    continue;
                }
                out.add(new OwnFill((int) number(o, "itemId"), "buy".equals(side), ts, Math.round(gp / (double) qty), qty));
            } catch (RuntimeException ignored) {
                // a damaged line is skipped
            }
        }
        return out;
    }

    /** The item's fills with xMin &lt;= time &lt;= xMax; the rest is dropped. */
    static List<OwnFill> visibleFills(List<OwnFill> fills, int itemId, long xMin, long xMax) {
        List<OwnFill> out = new ArrayList<>();
        for (OwnFill f : fills) {
            if (f.itemId == itemId && f.time >= xMin && f.time <= xMax) {
                out.add(f);
            }
        }
        return out;
    }

    private static String text(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    private static long number(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? 0 : e.getAsLong();
    }
}
