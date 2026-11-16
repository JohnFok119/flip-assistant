package com.flipassistant.alch;

import com.flipassistant.prices.PriceStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Finds the best items to buy at the Grand Exchange and cast High Level Alchemy on, from the Wiki prices in the
 * {@link PriceStore}. Pure logic: no network and no threads. It is separate from the flip suggestions.
 *
 * <p>For every item with an alch value and a fresh instant-sell price: buy price = latest low + 1 gp (the 1 hour
 * average low when the latest low is a lone outlier, see {@link #LOW_OUTLIER_RATIO});
 * profit per cast = alch value - buy price - the nature rune's latest low. Alching has no Grand Exchange tax.
 */
public final class AlchFinder {

    private AlchFinder() {
    }

    /** How many rows the finder returns. */
    public static final int TOP = 20;

    /** The instant-sell price must be at most this old (seconds). An item that trades under once an hour is dropped by the volume rule. */
    public static final long MAX_PRICE_AGE_SECONDS = 3600L;

    /** Items traded less than this many units in the last hour are left out. */
    public static final int MIN_HOURLY_VOLUME = 1;

    /** Gp added to the instant-sell price to get the price to bid. */
    public static final long BUY_OFFSET_GP = 1L;

    /**
     * Outlier guard, like the flip spike guard: when the latest instant-sell price is below this share of the 1 hour
     * average instant-sell price, it is a lone dump of a few units, not a price you can buy at. The 1 hour average is
     * used instead. (Maple shield: latest low 15 against a 1 hour average of 76; 15 < 0.7 x 76.)
     */
    public static final double LOW_OUTLIER_RATIO = 0.7;

    /**
     * The instant-sell price to base the buy price on: the latest low, unless it sits far under the 1 hour average
     * low (see {@link #LOW_OUTLIER_RATIO}), in which case that average. With no usable 1 hour average the latest low
     * is kept, because there is nothing to check it against.
     */
    static long trustedLow(long latestLow, PriceStore.Bucket hour) {
        if (hour != null && hour.avgLowPrice != null && hour.avgLowPrice > 0
                && latestLow < LOW_OUTLIER_RATIO * hour.avgLowPrice) {
            return hour.avgLowPrice;
        }
        return latestLow;
    }

    /** One item worth buying to alch. */
    public static final class Row {
        public final int itemId;
        public final String name;
        public final boolean members;
        public final int highalch;
        public final long buyPrice;
        public final long profitPerCast;
        /** The Grand Exchange buy limit per 4 hours; null when the Wiki lists none. */
        public final Integer limit;
        /** limit x profit per cast: the most this item can earn per 4 hours; null when the limit is unknown. */
        public final Long maxPer4h;
        /** Units traded at the instant-sell price in the last hour (the 1h low volume). */
        public final int hourlyVolume;
        /** How old the instant-sell price is, in seconds; -1 when its time is unknown (counts as stale). */
        public final long priceAgeSec;

        Row(int itemId, String name, boolean members, int highalch, long buyPrice, long profitPerCast, Integer limit,
            Long maxPer4h, int hourlyVolume) {
            this(itemId, name, members, highalch, buyPrice, profitPerCast, limit, maxPer4h, hourlyVolume, 0L);
        }

        Row(int itemId, String name, boolean members, int highalch, long buyPrice, long profitPerCast, Integer limit,
            Long maxPer4h, int hourlyVolume, long priceAgeSec) {
            this.priceAgeSec = priceAgeSec;
            this.itemId = itemId;
            this.name = name;
            this.members = members;
            this.highalch = highalch;
            this.buyPrice = buyPrice;
            this.profitPerCast = profitPerCast;
            this.limit = limit;
            this.maxPer4h = maxPer4h;
            this.hourlyVolume = hourlyVolume;
        }
    }

    /**
     * The best items right now, best profit per cast first (then higher volume, then lower item id), at most {@link #TOP}.
     * Empty when the nature rune has no price yet. {@code f2pOnly} leaves out members items.
     */
    public static List<Row> find(PriceStore store, boolean f2pOnly, long nowSec) {
        PriceStore.Latest nature = store.getLatest(AlchTracker.NATURE_RUNE_ID);
        if (nature == null || nature.low == null || nature.low <= 0) {
            return Collections.emptyList();
        }
        long natureCost = nature.low;

        List<Row> rows = new ArrayList<>();
        for (Map.Entry<Integer, PriceStore.ItemMapping> e : store.getAllMappings().entrySet()) {
            PriceStore.ItemMapping m = e.getValue();
            if (m.highalch <= 0 || m.name == null || (f2pOnly && m.members)) {
                continue;
            }
            PriceStore.Latest latest = store.getLatest(m.id);
            if (latest == null || latest.low == null || latest.low <= 0 || latest.lowTime == null
                    || nowSec - latest.lowTime > MAX_PRICE_AGE_SECONDS) {
                continue;
            }
            PriceStore.Bucket hour = store.getOneHour(m.id);
            int volume = hour == null ? 0 : hour.lowPriceVolume;
            if (volume < MIN_HOURLY_VOLUME) {
                continue;
            }
            long buy = trustedLow(latest.low, hour) + BUY_OFFSET_GP;
            long profit = m.highalch - buy - natureCost;
            if (profit <= 0) {
                continue;
            }
            // a limit that is known (positive) or absent (null) is fine; a zero or negative one is bad data
            if (m.limit != null && m.limit <= 0) {
                continue;
            }
            Long maxPer4h = m.limit == null ? null : m.limit * profit;
            rows.add(new Row(m.id, m.name, m.members, m.highalch, buy, profit, m.limit, maxPer4h, volume));
        }
        rows.sort((a, b) -> {
            int byProfit = Long.compare(b.profitPerCast, a.profitPerCast);
            if (byProfit != 0) {
                return byProfit;
            }
            int byVolume = Integer.compare(b.hourlyVolume, a.hourlyVolume);
            return byVolume != 0 ? byVolume : Integer.compare(a.itemId, b.itemId);
        });
        return rows.size() > TOP ? new ArrayList<>(rows.subList(0, TOP)) : rows;
    }

    /** True when the row's price is fresh enough for the normal list (known and at most {@link #MAX_PRICE_AGE_SECONDS} old). */
    public static boolean isFresh(Row row) {
        return row.priceAgeSec >= 0 && row.priceAgeSec <= MAX_PRICE_AGE_SECONDS;
    }

    /**
     * Every item with an alch value and a known instant-sell price, losses included: the pool the High alch tab
     * filters and searches in memory. Unlike {@link #find} it drops nothing but unpriced items (and members items
     * when {@code f2pOnly}); each row carries its price age and hourly volume so the tab can filter by them. It
     * still needs the nature rune's price. Best profit first, then higher volume, then lower item id.
     * An unusable (zero or negative) buy limit is shown as unknown.
     */
    public static List<Row> findAll(PriceStore store, boolean f2pOnly, long nowSec) {
        PriceStore.Latest nature = store.getLatest(AlchTracker.NATURE_RUNE_ID);
        if (nature == null || nature.low == null || nature.low <= 0) {
            return Collections.emptyList();
        }
        long natureCost = nature.low;
        List<Row> rows = new ArrayList<>();
        for (Map.Entry<Integer, PriceStore.ItemMapping> e : store.getAllMappings().entrySet()) {
            PriceStore.ItemMapping m = e.getValue();
            if (m.highalch <= 0 || m.name == null || (f2pOnly && m.members)) {
                continue;
            }
            PriceStore.Latest latest = store.getLatest(m.id);
            if (latest == null || latest.low == null || latest.low <= 0) {
                continue;
            }
            PriceStore.Bucket hour = store.getOneHour(m.id);
            int volume = hour == null ? 0 : hour.lowPriceVolume;
            long buy = trustedLow(latest.low, hour) + BUY_OFFSET_GP;
            long profit = m.highalch - buy - natureCost;
            Integer limit = m.limit != null && m.limit > 0 ? m.limit : null;
            Long maxPer4h = limit == null ? null : limit * profit;
            long age = latest.lowTime == null ? -1L : Math.max(0L, nowSec - latest.lowTime);
            rows.add(new Row(m.id, m.name, m.members, m.highalch, buy, profit, limit, maxPer4h, volume, age));
        }
        rows.sort((a, b) -> {
            int byProfit = Long.compare(b.profitPerCast, a.profitPerCast);
            if (byProfit != 0) {
                return byProfit;
            }
            int byVolume = Integer.compare(b.hourlyVolume, a.hourlyVolume);
            return byVolume != 0 ? byVolume : Integer.compare(a.itemId, b.itemId);
        });
        return rows;
    }
}
