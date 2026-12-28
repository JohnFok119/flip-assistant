package com.flipassistant.prices;

import com.google.gson.*;
import com.google.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;

import javax.inject.Inject;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Async client for the OSRS Wiki real-time prices API. Network goes only through the injected OkHttpClient. */
@Slf4j
@Singleton
public class WikiPriceClient {

    public static final String BASE_URL = "https://prices.runescape.wiki/api/v1/osrs";
    public static final String USER_AGENT = "Flip Assistant RuneLite plugin (github.com/JohnFok119)";
    static final long TIMESERIES_TTL_MS = 60_000L;

    /** Completion callback. Called on an OkHttp thread. */
    public interface Listener<T> {
        void onSuccess(T result);

        void onFailure(Throwable error);
    }

    /** One timeseries bucket. */
    public static final class TimeseriesPoint {
        public final long timestamp;
        public final Integer avgHighPrice;
        public final int highPriceVolume;
        public final Integer avgLowPrice;
        public final int lowPriceVolume;

        public TimeseriesPoint(long timestamp, Integer avgHighPrice, int highPriceVolume, Integer avgLowPrice, int lowPriceVolume) {
            this.timestamp = timestamp;
            this.avgHighPrice = avgHighPrice;
            this.highPriceVolume = highPriceVolume;
            this.avgLowPrice = avgLowPrice;
            this.lowPriceVolume = lowPriceVolume;
        }
    }

    private static final class CacheEntry {
        final long fetchedAtMs;
        final List<TimeseriesPoint> points;

        CacheEntry(long fetchedAtMs, List<TimeseriesPoint> points) {
            this.fetchedAtMs = fetchedAtMs;
            this.points = points;
        }
    }

    private final OkHttpClient client;
    private final Gson gson;
    private final PriceStore store;
    private final LongSupplier clockMs;
    private final Map<String, CacheEntry> timeseriesCache = new ConcurrentHashMap<>();

    @Inject
    public WikiPriceClient(OkHttpClient client, Gson gson, PriceStore store) {
        this(client, gson, store, System::currentTimeMillis);
    }

    WikiPriceClient(OkHttpClient client, Gson gson, PriceStore store, LongSupplier clockMs) {
        this.client = client;
        this.gson = gson;
        this.store = store;
        this.clockMs = clockMs;
    }

    private interface Parser<T> {
        T parse(JsonElement root, Response response);
    }

    private <T> void call(HttpUrl url, Parser<T> parser, Listener<T> listener) {
        Request request = new Request.Builder().url(url).header("User-Agent", USER_AGENT).build();
        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                log.debug("Wiki request failed: {}", url, e);
                if (listener != null) listener.onFailure(e);
            }

            @Override
            public void onResponse(Call call, Response response) {
                try (Response r = response) {
                    ResponseBody body = r.body();
                    if (!r.isSuccessful() || body == null) {
                        throw new IOException("HTTP " + r.code() + " for " + url);
                    }
                    JsonElement root = gson.fromJson(body.string(), JsonElement.class);
                    T result = parser.parse(root, r);
                    if (listener != null) listener.onSuccess(result);
                } catch (Exception e) {
                    log.debug("Wiki response failed: {}", url, e);
                    if (listener != null) listener.onFailure(e);
                }
            }
        });
    }

    private HttpUrl.Builder url(String path) {
        return HttpUrl.get(BASE_URL + path).newBuilder();
    }

    /** Fetch /latest into the store. Result is the Age header in seconds, or null if absent. */
    public void latest(Listener<Integer> listener) {
        call(url("/latest").build(), (root, response) -> {
            Map<Integer, PriceStore.Latest> out = new HashMap<>();
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject().getAsJsonObject("data").entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                out.put(Integer.valueOf(e.getKey()), new PriceStore.Latest(
                        optInt(o, "high"), optLong(o, "highTime"), optInt(o, "low"), optLong(o, "lowTime")));
            }
            store.putLatest(out);
            return parseAge(response.header("Age"));
        }, listener);
    }

    public void mapping(Listener<Void> listener) {
        call(url("/mapping").build(), (root, response) -> {
            Map<Integer, PriceStore.ItemMapping> out = new HashMap<>();
            for (JsonElement el : root.getAsJsonArray()) {
                JsonObject o = el.getAsJsonObject();
                int id = o.get("id").getAsInt();
                out.put(id, new PriceStore.ItemMapping(id, plainText(optString(o, "name")),
                        o.has("members") && !o.get("members").isJsonNull() && o.get("members").getAsBoolean(),
                        optInt(o, "limit"), intOr0(o, "value"), intOr0(o, "highalch"), intOr0(o, "lowalch"),
                        optString(o, "icon")));
            }
            store.putMapping(out);
            return null;
        }, listener);
    }

    public void fiveMinute(Listener<Void> listener) {
        buckets(url("/5m").build(), store::putFiveMinute, listener);
    }

    public void oneHour(Listener<Void> listener) {
        buckets(url("/1h").build(), store::putOneHour, listener);
    }

    /** The 1h buckets of the hour that started a day ago, for the pump guard. */
    public void dayAgo(Listener<Void> listener) {
        long start = clockMs.getAsLong() / 3_600_000L * 3600 - 24 * 3600;
        buckets(url("/1h").addQueryParameter("timestamp", String.valueOf(start)).build(), store::putDayAgo, listener);
    }

    private void buckets(HttpUrl url, Consumer<Map<Integer, PriceStore.Bucket>> put, Listener<Void> listener) {
        call(url, (root, response) -> {
            JsonObject top = root.getAsJsonObject();
            long ts = top.get("timestamp").getAsLong();
            Map<Integer, PriceStore.Bucket> out = new HashMap<>();
            for (Map.Entry<String, JsonElement> e : top.getAsJsonObject("data").entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                out.put(Integer.valueOf(e.getKey()), new PriceStore.Bucket(ts, optInt(o, "avgHighPrice"),
                        intOr0(o, "highPriceVolume"), optInt(o, "avgLowPrice"), intOr0(o, "lowPriceVolume")));
            }
            put.accept(out);
            return null;
        }, listener);
    }

    /** On-demand timeseries, cached in memory per (item, timestep) for 60 s. timestep: 5m, 1h, 6h or 24h. */
    public void timeseries(int itemId, String timestep, Listener<List<TimeseriesPoint>> listener) {
        String key = itemId + ":" + timestep;
        CacheEntry cached = timeseriesCache.get(key);
        if (cached != null && clockMs.getAsLong() - cached.fetchedAtMs < TIMESERIES_TTL_MS) {
            if (listener != null) listener.onSuccess(cached.points);
            return;
        }
        HttpUrl u = url("/timeseries").addQueryParameter("id", String.valueOf(itemId))
                .addQueryParameter("timestep", timestep).build();
        call(u, (root, response) -> {
            List<TimeseriesPoint> pts = new ArrayList<>();
            for (JsonElement el : root.getAsJsonObject().getAsJsonArray("data")) {
                JsonObject o = el.getAsJsonObject();
                pts.add(new TimeseriesPoint(o.get("timestamp").getAsLong(), optInt(o, "avgHighPrice"),
                        intOr0(o, "highPriceVolume"), optInt(o, "avgLowPrice"), intOr0(o, "lowPriceVolume")));
            }
            List<TimeseriesPoint> frozen = Collections.unmodifiableList(pts);
            timeseriesCache.values().removeIf(c -> clockMs.getAsLong() - c.fetchedAtMs >= TIMESERIES_TTL_MS);
            timeseriesCache.put(key, new CacheEntry(clockMs.getAsLong(), frozen));
            return frozen;
        }, listener);
    }

    static Integer parseAge(String header) {
        if (header == null) return null;
        try {
            return Integer.valueOf(header.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer optInt(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? null : e.getAsInt();
    }

    private static Long optLong(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? null : e.getAsLong();
    }

    private static int intOr0(JsonObject o, String k) {
        Integer v = optInt(o, k);
        return v == null ? 0 : v;
    }

    /** Names end up in Swing labels, which run HTML (it can load pictures from any address): no tags. */
    private static String plainText(String s) {
        return s == null ? null : s.replaceAll("[<>]", "");
    }

    private static String optString(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }
}
