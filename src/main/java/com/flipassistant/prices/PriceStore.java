package com.flipassistant.prices;

import com.google.inject.Singleton;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Thread-safe in-memory store of Wiki price data. Getters return immutable snapshots. */
@Singleton
public class PriceStore {

    /** Latest instant prices. Any field may be null when the Wiki has no trade on that side. */
    public static final class Latest {
        public final Integer high;
        public final Long highTime;
        public final Integer low;
        public final Long lowTime;

        public Latest(Integer high, Long highTime, Integer low, Long lowTime) {
            this.high = high;
            this.highTime = highTime;
            this.low = low;
            this.lowTime = lowTime;
        }
    }

    /** One /5m or /1h bucket for an item. Prices are null when nothing traded on that side. */
    public static final class Bucket {
        public final long timestamp;
        public final Integer avgHighPrice;
        public final int highPriceVolume;
        public final Integer avgLowPrice;
        public final int lowPriceVolume;

        public Bucket(long timestamp, Integer avgHighPrice, int highPriceVolume, Integer avgLowPrice, int lowPriceVolume) {
            this.timestamp = timestamp;
            this.avgHighPrice = avgHighPrice;
            this.highPriceVolume = highPriceVolume;
            this.avgLowPrice = avgLowPrice;
            this.lowPriceVolume = lowPriceVolume;
        }
    }

    /** Static item data from /mapping. limit is null when the Wiki lists no buy limit. */
    public static final class ItemMapping {
        public final int id;
        public final String name;
        public final boolean members;
        public final Integer limit;
        public final int value;
        public final int highalch;
        public final int lowalch;
        public final String icon;

        public ItemMapping(int id, String name, boolean members, Integer limit, int value, int highalch, int lowalch, String icon) {
            this.id = id;
            this.name = name;
            this.members = members;
            this.limit = limit;
            this.value = value;
            this.highalch = highalch;
            this.lowalch = lowalch;
            this.icon = icon;
        }
    }

    private final Map<Integer, Latest> latest = new ConcurrentHashMap<>();
    private final Map<Integer, Bucket> fiveMin = new ConcurrentHashMap<>();
    private final Map<Integer, Bucket> oneHour = new ConcurrentHashMap<>();
    /** The 1h buckets of the hour that started a day ago. */
    private volatile Map<Integer, Bucket> dayAgo = Collections.emptyMap();
    private final Map<Integer, ItemMapping> mapping = new ConcurrentHashMap<>();

    // set the first time each of the three feeds the engine needs has been stored (/5m is not needed for a suggestion)
    private volatile boolean mappingLoaded;
    private volatile boolean latestLoaded;
    private volatile boolean oneHourLoaded;

    /**
     * True once /mapping, /latest and /1h have each loaded at least once. Until then the engine's prices are
     * incomplete (Quick prices skip the 1h clamp, items have no limit or member flag), so no suggestion is made.
     */
    public boolean ready() {
        return mappingLoaded && latestLoaded && oneHourLoaded;
    }

    public void putLatest(Map<Integer, Latest> data) {
        latest.putAll(Objects.requireNonNull(data));
        latestLoaded = true;
    }

    public void putFiveMinute(Map<Integer, Bucket> data) {
        fiveMin.putAll(Objects.requireNonNull(data));
    }

    public void putOneHour(Map<Integer, Bucket> data) {
        oneHour.putAll(Objects.requireNonNull(data));
        oneHourLoaded = true;
    }

    /** Replaces the whole set: an item without a trade in that hour has no day-old price. */
    public void putDayAgo(Map<Integer, Bucket> data) {
        dayAgo = new HashMap<>(data);
    }

    public void putMapping(Map<Integer, ItemMapping> data) {
        mapping.putAll(Objects.requireNonNull(data));
        mappingLoaded = true;
    }

    public Latest getLatest(int itemId) {
        return latest.get(itemId);
    }

    public Bucket getFiveMinute(int itemId) {
        return fiveMin.get(itemId);
    }

    public Bucket getOneHour(int itemId) {
        return oneHour.get(itemId);
    }

    public Bucket getDayAgo(int itemId) {
        return dayAgo.get(itemId);
    }

    public ItemMapping getMapping(int itemId) {
        return mapping.get(itemId);
    }

    /** Immutable copy of every mapped item. */
    public Map<Integer, ItemMapping> getAllMappings() {
        return Collections.unmodifiableMap(new HashMap<>(mapping));
    }
}
