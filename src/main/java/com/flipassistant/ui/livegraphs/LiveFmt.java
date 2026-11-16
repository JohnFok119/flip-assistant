package com.flipassistant.ui.livegraphs;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Pure text formatters shared by the Live graphs views. */
public final class LiveFmt {

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.US).withZone(ZoneOffset.UTC);

    private LiveFmt() {
    }

    /** "Updating…" until the first load, then "Updated 5s ago" / "3m ago" / "2h ago". */
    public static String updatedAgo(long nowMs, long lastMs) {
        if (lastMs <= 0) {
            return "Updating…";
        }
        long sec = Math.max(0, (nowMs - lastMs) / 1000);
        if (sec < 60) {
            return "Updated " + sec + "s ago";
        }
        long min = sec / 60;
        if (min < 60) {
            return "Updated " + min + "m ago";
        }
        return "Updated " + (min / 60) + "h ago";
    }

    /** True when data has loaded before but is 3 minutes or older. */
    public static boolean isStale(long nowMs, long lastMs) {
        return lastMs > 0 && nowMs - lastMs >= 180_000L;
    }

    /** 1,234,567 */
    public static String gp(long v) {
        return String.format(Locale.US, "%,d", v);
    }

    /** Short gp: 950, 9.3K, 142K, 1.42M, 2.1B. Keeps the sign. */
    public static String gpShort(long v) {
        long a = Math.abs(v);
        String sign = v < 0 ? "-" : "";
        if (a < 1_000) {
            return sign + a;
        }
        if (a < 1_000_000) {
            return sign + scaled(a / 1_000.0, 1_000, a, "K");
        }
        if (a < 1_000_000_000L) {
            return sign + scaled(a / 1_000_000.0, 1_000_000, a, "M");
        }
        return sign + trim(a / 1_000_000_000.0, 2) + "B";
    }

    /** 3 significant digits at most: 9.3K, 93K, 930K; K rolls to M at 999.5K. */
    private static String scaled(double value, long unit, long raw, String suffix) {
        if (value >= 100) {
            long r = Math.round(value);
            if (r >= 1_000 && unit == 1_000) {
                return "1M";
            }
            return r + suffix;
        }
        if (unit == 1_000) {
            return value >= 10 ? Math.round(value) + suffix : trim(value, 1) + suffix;
        }
        return trim(value, 2) + suffix;
    }

    private static String trim(double v, int decimals) {
        String s = String.format(Locale.US, "%." + decimals + "f", v);
        if (s.indexOf('.') >= 0) {
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return s;
    }

    /** Percent change from start to end; null when start is not positive. */
    public static Double changePct(long start, long end) {
        if (start <= 0) {
            return null;
        }
        return (end - start) * 100.0 / start;
    }

    /** "+1.2%", "-0.4%", "0.0%" or "-" for null. */
    public static String pct(Double p) {
        if (p == null) {
            return "-";
        }
        double r = Math.round(p * 10) / 10.0;
        if (r == 0) {
            return "0.0%";
        }
        return String.format(Locale.US, "%+.1f%%", r);
    }

    /** Pill text with the arrow: "▲ 1.2%", "▼ 0.4%"; "-" for null. */
    public static String pillText(Double p) {
        if (p == null) {
            return "-";
        }
        double r = Math.round(p * 10) / 10.0;
        String arrow = r < 0 ? "▼" : "▲";
        return String.format(Locale.US, "%s %.1f%%", arrow, Math.abs(r));
    }

    /** "1,054 / 4,160" */
    public static String fillText(long filled, long quantity) {
        return gp(filled) + " / " + gp(quantity);
    }

    /** Whole percent filled, 0 to 100; 0 when quantity is not positive. */
    public static int fillPct(long filled, long quantity) {
        if (quantity <= 0) {
            return 0;
        }
        return (int) Math.max(0, Math.min(100, Math.round(filled * 100.0 / quantity)));
    }

    /** "MM-DD HH:MM" in UTC from epoch seconds. */
    public static String stamp(long epochSec) {
        return STAMP.format(Instant.ofEpochSecond(epochSec));
    }

    /** The hover line of the big chart: "MM-DD HH:MM UTC High 144 Low 140 Vol 1,200". */
    public static String hoverText(long epochSec, Long high, Long low, long volume) {
        return stamp(epochSec) + " UTC  High " + (high == null ? "-" : gp(high))
                + "  Low " + (low == null ? "-" : gp(low)) + "  Vol " + gp(volume);
    }

    /** The default OHLC strip: "O 140  H 150  L 138  C 144  Vol 1h 9.3K". */
    public static String ohlcText(long open, long high, long low, long close, long volume1h) {
        return "O " + gp(open) + "  H " + gp(high) + "  L " + gp(low) + "  C " + gp(close)
                + "  Vol 1h " + gpShort(volume1h);
    }
}
