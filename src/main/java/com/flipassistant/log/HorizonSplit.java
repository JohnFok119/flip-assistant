package com.flipassistant.log;

import com.flipassistant.model.FlipV2;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.Transaction;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Splits flip profit by the horizon (Quick / Swing / Long) of the suggestion each flip came from. Pure: it only
 * reads the suggestion log lines, the flips and the transactions it is given.
 *
 * <p>The link: a flip's id is the id of its first buy transaction. That transaction was booked in the same moment
 * as a "fill" line of the suggestion log (same slot, item, quantity and gold, within a few seconds), and the fill
 * line carries the {@code sid} of the suggestion the offer came from. The horizon is the one logged on that
 * suggestion line. A flip with no such fill, no sid, or a suggestion without a horizon is Manual.
 *
 * <p>Suggestion ids count from 1 again each time the plugin starts, so a fill is resolved against the latest
 * suggestion line with that sid <em>before</em> it in the log.
 */
public final class HorizonSplit {

    public enum Bucket { QUICK, SWING, LONG, MANUAL }

    /** The Flipping Copilot hourly profit used as the yardstick in the developer profit split. */
    public static final long BENCHMARK_GP_PER_HOUR = 227_000L;

    /** A fill line and a transaction made in the same event may land in different seconds. */
    static final long MATCH_WINDOW_SECONDS = 5;

    /** Profit and number of flips in one bucket. */
    public static final class Entry {
        public long profit;
        public int flips;
    }

    /** One entry per bucket, always all four. */
    public static final class Result {
        private final Map<Bucket, Entry> byBucket = new EnumMap<>(Bucket.class);

        Result() {
            for (Bucket b : Bucket.values()) {
                byBucket.put(b, new Entry());
            }
        }

        public Entry get(Bucket bucket) {
            return byBucket.get(bucket);
        }

        /** A result with nothing in any bucket. */
        public static Result empty() {
            return new Result();
        }

        /** Adds another result's profit and flips into this one (one split per account, then merged). */
        public void merge(Result other) {
            for (Bucket b : Bucket.values()) {
                Entry mine = byBucket.get(b);
                Entry theirs = other.byBucket.get(b);
                mine.profit += theirs.profit;
                mine.flips += theirs.flips;
            }
        }

        void add(Bucket bucket, long profit) {
            Entry e = byBucket.get(bucket);
            e.profit += profit;
            e.flips += 1;
        }
    }

    /** A buy fill of the log that came from a suggestion with a known horizon. */
    private static final class Fill {
        final long ts;
        final int slot;
        final int itemId;
        final long qty;
        final long gp;
        final Bucket bucket;

        Fill(long ts, int slot, int itemId, long qty, long gp, Bucket bucket) {
            this.ts = ts;
            this.slot = slot;
            this.itemId = itemId;
            this.qty = qty;
            this.gp = gp;
            this.bucket = bucket;
        }
    }

    private HorizonSplit() {
    }

    public static Result split(List<String> logLines, List<FlipV2> flips, List<Transaction> transactions) {
        List<Fill> fills = readFills(logLines);
        Map<UUID, Transaction> txById = new HashMap<>();
        for (Transaction t : transactions) {
            if (t != null && t.getId() != null) {
                txById.put(t.getId(), t);
            }
        }
        Result result = new Result();
        for (FlipV2 flip : flips) {
            result.add(bucketOf(flip, txById.get(flip.getId()), fills), flip.getProfit());
        }
        return result;
    }

    private static Bucket bucketOf(FlipV2 flip, Transaction firstBuy, List<Fill> fills) {
        if (firstBuy == null || firstBuy.getType() != OfferStatus.BUY || firstBuy.getTimestamp() == null) {
            return Bucket.MANUAL;
        }
        long ts = firstBuy.getTimestamp().getEpochSecond();
        Fill best = null;
        for (Fill f : fills) {
            if (f.itemId != firstBuy.getItemId() || f.slot != firstBuy.getBoxId()
                    || f.qty != firstBuy.getQuantity() || f.gp != firstBuy.getAmountSpent()) {
                continue;
            }
            long diff = Math.abs(f.ts - ts);
            if (diff <= MATCH_WINDOW_SECONDS && (best == null || diff < Math.abs(best.ts - ts))) {
                best = f;
            }
        }
        return best == null ? Bucket.MANUAL : best.bucket;
    }

    /** Reads the log in order, so each fill sees the latest suggestion line with its sid. */
    private static List<Fill> readFills(List<String> logLines) {
        Map<Integer, Bucket> bucketBySid = new HashMap<>();
        List<Fill> fills = new ArrayList<>();
        JsonParser parser = new JsonParser();
        for (String raw : logLines) {
            if (raw == null || raw.trim().isEmpty()) {
                continue;
            }
            JsonObject o;
            try {
                JsonElement parsed = parser.parse(raw);
                if (!parsed.isJsonObject()) {
                    continue;
                }
                o = parsed.getAsJsonObject();
            } catch (JsonParseException e) {
                continue;
            }
            String ev = string(o, "ev");
            if ("suggestion".equals(ev)) {
                Long sid = number(o, "sid");
                if (sid == null) {
                    continue;
                }
                Bucket b = bucketFor(string(o, "horizon"));
                if (b == Bucket.MANUAL) {
                    bucketBySid.remove(sid.intValue());
                } else {
                    bucketBySid.put(sid.intValue(), b);
                }
            } else if ("fill".equals(ev) && "buy".equals(string(o, "side"))) {
                Long sid = number(o, "sid");
                Long ts = number(o, "ts");
                Long slot = number(o, "slot");
                Long item = number(o, "itemId");
                Long qty = number(o, "deltaQty");
                Long gp = number(o, "deltaGp");
                if (sid == null || ts == null || slot == null || item == null || qty == null || gp == null) {
                    continue;
                }
                Bucket b = bucketBySid.get(sid.intValue());
                if (b != null) {
                    fills.add(new Fill(ts, slot.intValue(), item.intValue(), qty, gp, b));
                }
            }
        }
        return fills;
    }

    private static Bucket bucketFor(String horizon) {
        if (horizon == null) {
            return Bucket.MANUAL;
        }
        switch (horizon.toLowerCase()) {
            case "quick":
                return Bucket.QUICK;
            case "swing":
                return Bucket.SWING;
            case "long":
                return Bucket.LONG;
            default:
                return Bucket.MANUAL;
        }
    }

    private static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || !e.isJsonPrimitive() ? null : e.getAsString();
    }

    private static Long number(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        return e.getAsLong();
    }

    // ---------------------------------------------------------------- benchmark

    /** How far above (positive) or below (negative) the benchmark an hourly profit is, in percent. */
    public static double benchmarkPercent(long hourlyProfit) {
        return (hourlyProfit - BENCHMARK_GP_PER_HOUR) * 100.0 / BENCHMARK_GP_PER_HOUR;
    }

    /** "+82%" above the benchmark, "−45%" below it (a real minus sign). */
    public static String benchmarkText(long hourlyProfit) {
        long pct = Math.round(benchmarkPercent(hourlyProfit));
        return pct >= 0 ? "+" + pct + "%" : "−" + (-pct) + "%";
    }
}
