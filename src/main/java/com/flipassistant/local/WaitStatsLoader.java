package com.flipassistant.local;

import com.flipassistant.engine.WaitStats;
import com.flipassistant.engine.WaitStats.WaitStat;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Reads the bundled wait_stats.json class resource. Never throws: a missing or malformed file gives empty stats. */
public final class WaitStatsLoader {

    public static final String DEFAULT_RESOURCE = "/com/flipassistant/wait_stats.json";

    private final Gson gson;
    private final String resource;

    public WaitStatsLoader(Gson gson) {
        this(gson, DEFAULT_RESOURCE);
    }

    public WaitStatsLoader(Gson gson, String resource) {
        this.gson = gson;
        this.resource = resource;
    }

    public WaitStats load() {
        try (InputStream in = getClass().getResourceAsStream(resource)) {
            if (in == null) {
                return WaitStats.empty();
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return parse(gson.fromJson(reader, JsonObject.class));
            }
        } catch (Exception e) {
            return WaitStats.empty();
        }
    }

    private static WaitStats parse(JsonObject root) {
        if (root == null || !root.has("items") || !root.get("items").isJsonObject()) {
            return WaitStats.empty();
        }
        Map<Integer, WaitStat> out = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("items").entrySet()) {
            try {
                JsonArray a = e.getValue().getAsJsonArray();
                if (a.size() < 6) {
                    continue;
                }
                Double median = a.get(3).isJsonNull() ? null : a.get(3).getAsDouble();
                out.put(Integer.parseInt(e.getKey()), new WaitStat(a.get(0).getAsDouble(), a.get(1).getAsDouble(),
                        a.get(2).getAsDouble(), median, a.get(4).getAsDouble(), a.get(5).getAsInt()));
            } catch (RuntimeException skip) {
                // one bad row is dropped, the rest still load
            }
        }
        return out.isEmpty() ? WaitStats.empty() : new WaitStats(out);
    }
}
