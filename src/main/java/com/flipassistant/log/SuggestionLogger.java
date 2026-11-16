package com.flipassistant.log;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.controller.Persistance;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.local.EngineAdapter;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.SavedOffer;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.Transaction;
import com.flipassistant.prices.PriceStore;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.GrandExchangeOfferState;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Local proof log. Writes one JSON object per line ("v":1) for every suggestion shown and for what the player then
 * did in the Grand Exchange, so suggestions can be matched to outcomes later. Files are written through
 * {@link Persistance} (RuneLite's {@code Filepath}) only. A line never holds the display name or the account hash;
 * the only account reference is the small local account id on session lines.
 */
@Slf4j
@Singleton
public class SuggestionLogger {

    public static final int SCHEMA_VERSION = 1;
    public static final String FILE_TEMPLATE = "acc_%d_suggestion_log.jsonl";
    public static final String EXPORT_FOLDER = "exports";
    /** A cancel followed by a new offer for the same item and side within this many seconds is a re-price. */
    public static final long REPRICE_WINDOW_SECONDS = 5 * 60;

    /** Where lines go. The live one is backed by {@link Persistance}; tests use an in-memory one. */
    public interface Store {
        void append(long accountHash, String line);

        List<String> read(long accountHash);

        List<Transaction> transactions(long accountHash);

        /** @return the path of the written export file as text, or null when writing failed */
        String writeExport(String fileName, List<String> lines);
    }

    private static final class PersistanceStore implements Store {
        private final Persistance persistance;

        PersistanceStore(Persistance persistance) {
            this.persistance = persistance;
        }

        @Override
        public void append(long accountHash, String line) {
            persistance.appendLine(String.format(FILE_TEMPLATE, accountHash), line);
        }

        @Override
        public List<String> read(long accountHash) {
            return persistance.readLines(String.format(FILE_TEMPLATE, accountHash));
        }

        @Override
        public List<Transaction> transactions(long accountHash) {
            return persistance.loadTransactions(accountHash);
        }

        @Override
        public String writeExport(String fileName, List<String> lines) {
            return persistance.writeLinesInSubfolder(EXPORT_FOLDER, fileName, lines);
        }
    }

    /** The offer in one slot, as far as the logger knows it. */
    private static final class Tracked {
        final Integer sid;

        Tracked(Integer sid) {
            this.sid = sid;
        }
    }

    /** A recent cancel, kept so a new offer for the same item and side can be seen as a re-price. */
    private static final class Cancel {
        final long ts;
        final long price;
        final Integer sid;

        Cancel(long ts, long price, Integer sid) {
            this.ts = ts;
            this.price = price;
            this.sid = sid;
        }
    }

    private final Store store;
    private final Gson gson;
    private final Gson lineGson;
    private final PriceStore priceStore;

    private final Map<Integer, Tracked> slots = new HashMap<>();
    private final Map<String, Cancel> recentCancels = new HashMap<>();
    private final Map<String, Integer> sidByItemAndSide = new HashMap<>();
    private String lastKey;
    private Integer lastSid;
    private int lastItemId;
    private String lastType;
    private Long sessionHash;
    /** Posts the trade lines to chat; null in tests that only look at the log. */
    private final ChatReporter chatReporter;

    /** Read at each use, so the Developer logging setting takes effect without a restart. */
    private final BooleanSupplier developerLogging;

    @Inject
    public SuggestionLogger(Persistance persistance, Gson gson, PriceStore priceStore, ChatReporter chatReporter,
                            FlipAssistantConfig config) {
        this(new PersistanceStore(persistance), gson, priceStore, chatReporter, config::developerLogging);
    }

    public SuggestionLogger(Store store, Gson gson, PriceStore priceStore) {
        this(store, gson, priceStore, null);
    }

    public SuggestionLogger(Store store, Gson gson, PriceStore priceStore, ChatReporter chatReporter) {
        this(store, gson, priceStore, chatReporter, () -> true);
    }

    public SuggestionLogger(Store store, Gson gson, PriceStore priceStore, ChatReporter chatReporter,
                            BooleanSupplier developerLogging) {
        this.developerLogging = developerLogging;
        this.chatReporter = chatReporter;
        this.store = store;
        this.gson = gson;
        this.lineGson = gson.newBuilder().serializeNulls().create();
        this.priceStore = priceStore;
    }

    // ---------------------------------------------------------------- fill listeners

    /** Told (on the thread that logs, the client thread) after a fill line was written; keep it quick. */
    private final java.util.List<Runnable> fillListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public void addFillListener(Runnable listener) {
        fillListeners.add(listener);
    }

    public void removeFillListener(Runnable listener) {
        fillListeners.remove(listener);
    }

    // ---------------------------------------------------------------- session

    public synchronized void startSession(long accountHash, int accountId, long nowSec) {
        if (sessionHash != null && sessionHash == accountHash) {
            return; // a world hop fires the login state again
        }
        if (sessionHash != null) {
            endSession(nowSec);
        }
        sessionHash = accountHash;
        resetState();
        JsonObject o = line("session_start", nowSec);
        o.addProperty("acct", accountId);
        store.append(accountHash, lineGson.toJson(o));
    }

    public synchronized void endSession(long nowSec) {
        if (sessionHash == null) {
            return;
        }
        long hash = sessionHash;
        JsonObject o = line("session_end", nowSec);
        store.append(hash, lineGson.toJson(o));
        sessionHash = null;
        resetState();
    }

    private void resetState() {
        slots.clear();
        recentCancels.clear();
        sidByItemAndSide.clear();
        lastKey = null;
        lastSid = null;
        lastItemId = 0;
        lastType = null;
    }

    // ---------------------------------------------------------------- suggestions

    /**
     * Logs the suggestion now shown, unless it is the same type, item, price and quantity as the last one logged.
     *
     * @param c the engine objects behind this suggestion, or null when not available
     */
    public synchronized void logSuggestion(long accountHash, Suggestion s, EngineAdapter.Computation c, long nowSec) {
        if (s == null || s.isLoadingPrices()) {
            return; // the "Loading prices" placeholder is not something the engine suggested
        }
        String key = s.getType() + "|" + s.getItemId() + "|" + s.getPrice() + "|" + s.getQuantity();
        if (key.equals(lastKey)) {
            return;
        }
        lastKey = key;
        lastSid = s.getId();
        lastItemId = s.getItemId();
        boolean haveEngine = c != null && c.suggestionId == s.getId();
        lastType = haveEngine ? c.suggestion.type.name().toLowerCase() : s.getType().apiValue();

        boolean details = developerLogging.getAsBoolean(); // engine details only with Developer logging on
        JsonObject o = line("suggestion", nowSec);
        o.addProperty("sid", s.getId());
        o.addProperty("type", lastType);
        o.addProperty("itemId", s.getItemId());
        o.addProperty("price", s.getPrice());
        o.addProperty("qty", s.getQuantity());
        if (haveEngine) {
            o.addProperty("horizon", c.suggestion.horizon.name().toLowerCase());
            if (details) {
                o.addProperty("risk", c.settings.risk.name().toLowerCase());
                o.addProperty("timeframeMin", c.timeframeMinutes);
            }
            o.addProperty("expectedProfit", c.suggestion.expectedProfit);
            if (details) {
                o.addProperty("expectedCycleHours", c.suggestion.expectedCycleHours);
            }
            o.addProperty("confidence", c.suggestion.confidence);
            o.addProperty("reason", c.suggestion.reason == null ? null : c.suggestion.reason.name().toLowerCase());
        }
        if (s.getItemId() > 0) {
            if (details) {
                addMarketInputs(o, s.getItemId(), haveEngine ? c : null, nowSec);
            }
            String side = s.isBuySuggestion() || s.isAbortSuggestion() ? "buy" : s.isSellSuggestion() ? "sell" : null;
            if (side != null) {
                sidByItemAndSide.put(s.getItemId() + "|" + side, s.getId());
            }
        }
        if (haveEngine && (c.suggestion.type == com.flipassistant.engine.SuggestionType.BUY
                || c.suggestion.type == com.flipassistant.engine.SuggestionType.MODIFY)) {
            addGuards(o, c, s.getItemId(), s.getPrice(), s.getQuantity());
        }
        if (haveEngine) {
            o.addProperty("cash", c.account.cash);
            o.addProperty("freeSlots", c.account.freeSlots());
            if (details) {
                o.addProperty("reservedSlots", c.account.reservedSlots);
            }
        }
        store.append(accountHash, lineGson.toJson(o));
    }

    /**
     * The guard modes, the inputs the guards would read for the suggested item, and the verdicts of the guards
     * that are not OFF (G1 and G2 so far; the net margin is expectedProfit over price x quantity).
     */
    private static void addGuards(JsonObject o, EngineAdapter.Computation c, int itemId, long price, long quantity) {
        JsonObject guards = new JsonObject();
        JsonObject modes = new JsonObject();
        for (Map.Entry<com.flipassistant.engine.GuardModes.Guard, com.flipassistant.engine.GuardMode> e
                : c.settings.guardModes.asMap().entrySet()) {
            modes.addProperty(e.getKey().name(), e.getValue().name().toLowerCase());
        }
        guards.add("modes", modes);
        com.flipassistant.engine.ItemMarket item = c.market == null ? null : c.market.get(itemId);
        com.flipassistant.engine.ItemMarket nature = c.market == null ? null
                : c.market.get(EngineAdapter.NATURE_RUNE_ITEM_ID);
        com.flipassistant.engine.ItemHistory h = item == null ? null : item.history;
        com.flipassistant.engine.ItemHistory nh = nature == null ? null : nature.history;
        JsonObject inputs = new JsonObject();
        put(inputs, "spreadNoisePct", h == null ? null : h.spreadNoisePct);
        put(inputs, "trend7dPct", h == null ? null : h.trend7dPct);
        put(inputs, "samples5m", h == null ? null : h.samples5m);
        put(inputs, "samples1h", h == null ? null : h.samples1h);
        put(inputs, "guidePrice", item == null ? null : item.guidePrice);
        put(inputs, "highAlch", item == null ? null : item.highAlch);
        put(inputs, "natureTrend7dPct", nh == null ? null : nh.trend7dPct);
        put(inputs, "natureInstabuy", nh == null ? null : nh.instabuy5m);
        // G7: the fill chance the guard reads for the suggestion's horizon (p_1h Quick, p_8h Swing; none for Long)
        com.flipassistant.engine.WaitStats.WaitStat stat = c.market == null ? null : c.market.waitStats.get(itemId);
        Double fillP = com.flipassistant.engine.ItemEvaluator.fillOdds(stat, c.suggestion.horizon);
        put(inputs, "fillP", fillP);
        if (stat == null) {
            inputs.add("waitStats", com.google.gson.JsonNull.INSTANCE);
        } else {
            JsonObject ws = new JsonObject();
            ws.addProperty("p1h", stat.p1h);
            ws.addProperty("p8h", stat.p8h);
            ws.addProperty("p24h", stat.p24h);
            put(ws, "medianHours", stat.medianHours);
            ws.addProperty("medianNetMarginPct", stat.medianNetMarginPct);
            ws.addProperty("samples", stat.samples);
            inputs.add("waitStats", ws);
        }
        guards.add("inputs", inputs);
        // expectedProfit is the buy-side market margin only on a BUY; on a MODIFY it is not, so no verdicts there
        boolean isBuy = c.suggestion.type == com.flipassistant.engine.SuggestionType.BUY;
        Double netMarginPct = price == 0 || quantity == 0 || c.suggestion.expectedProfit == 0 ? null
                : c.suggestion.expectedProfit / ((double) price * quantity) * 100.0;
        JsonObject verdicts = new JsonObject();
        if (isBuy && c.settings.guardModes.get(com.flipassistant.engine.GuardModes.Guard.G1)
                != com.flipassistant.engine.GuardMode.OFF) {
            verdicts.addProperty("G1", com.flipassistant.engine.Guards
                    .g1SafetyBuffer(netMarginPct, h == null ? null : h.spreadNoisePct).label());
        }
        if (isBuy && c.settings.guardModes.get(com.flipassistant.engine.GuardModes.Guard.G2)
                != com.flipassistant.engine.GuardMode.OFF) {
            com.flipassistant.engine.Guards.SizeResult size = com.flipassistant.engine.Guards.g2SizeByMargin(netMarginPct);
            verdicts.addProperty("G2", size.verdict.label());
            put(verdicts, "G2factor", size.factor);
        }
        if (isBuy && c.settings.guardModes.get(com.flipassistant.engine.GuardModes.Guard.G3)
                != com.flipassistant.engine.GuardMode.OFF) {
            verdicts.addProperty("G3", com.flipassistant.engine.Guards
                    .g3Trend(h == null ? null : h.trend7dPct).label());
        }
        if (isBuy && c.settings.guardModes.get(com.flipassistant.engine.GuardModes.Guard.G4)
                != com.flipassistant.engine.GuardMode.OFF) {
            verdicts.addProperty("G4", com.flipassistant.engine.Guards.g4AlchFloor(price,
                    item == null ? null : item.highAlch, nh == null ? null : nh.instabuy5m,
                    nh == null ? null : nh.trend7dPct).label());
        }
        if (isBuy && c.settings.guardModes.get(com.flipassistant.engine.GuardModes.Guard.G6)
                != com.flipassistant.engine.GuardMode.OFF) {
            Long guide = item == null ? null : item.guidePrice;
            verdicts.addProperty("G6", com.flipassistant.engine.Guards.g6GuidePrice(price, guide).label());
            put(verdicts, "G6gapPct", guide == null || guide == 0 ? null : (price / (double) guide - 1) * 100.0);
        }
        if (isBuy && c.settings.guardModes.get(com.flipassistant.engine.GuardModes.Guard.G7)
                != com.flipassistant.engine.GuardMode.OFF) {
            verdicts.addProperty("G7", com.flipassistant.engine.Guards.g7FillOdds(fillP).label());
        }
        if (c.suggestion.type == com.flipassistant.engine.SuggestionType.MODIFY
                && c.settings.guardModes.get(com.flipassistant.engine.GuardModes.Guard.G5)
                != com.flipassistant.engine.GuardMode.OFF) {
            // exactly one non-empty slot of this item, and it is a sell: otherwise the match is ambiguous
            com.flipassistant.engine.Slot sellSlot = null;
            int mine = 0;
            for (com.flipassistant.engine.Slot sl : c.account.slots) {
                if (!sl.empty && sl.itemId == itemId) {
                    mine++;
                    sellSlot = sl;
                }
            }
            if (mine == 1 && !sellSlot.buy) {
                com.flipassistant.engine.ReasonCode exit = c.suggestion.exitReason;
                com.flipassistant.engine.ReasonCode why = exit != null ? exit : c.suggestion.reason;
                verdicts.addProperty("G5", com.flipassistant.engine.Guards.g5NoRepriceBelowCost(price,
                        sellSlot.avgBuyPrice, itemId, why == null ? null : why.name()).label());
                put(inputs, "avgBuy", sellSlot.avgBuyPrice);
                inputs.addProperty("exitReason", exit == null ? null : exit.name().toLowerCase());
            }
        }
        guards.add("verdicts", verdicts);
        o.add("guards", guards);
    }

    private void addMarketInputs(JsonObject o, int itemId, EngineAdapter.Computation c, long nowSec) {
        PriceStore.Latest latest = priceStore.getLatest(itemId);
        put(o, "latestHigh", latest == null ? null : latest.high);
        put(o, "latestHighTime", latest == null ? null : latest.highTime);
        put(o, "latestLow", latest == null ? null : latest.low);
        put(o, "latestLowTime", latest == null ? null : latest.lowTime);
        addBucket(o, "m5", priceStore.getFiveMinute(itemId));
        addBucket(o, "h1", priceStore.getOneHour(itemId));
        PriceStore.ItemMapping mapping = priceStore.getMapping(itemId);
        Long limit = mapping == null || mapping.limit == null ? null : Long.valueOf(mapping.limit);
        put(o, "buyLimit", limit);
        Long left = c == null ? limit : BuyLimitUsage.limitLeft(limit, c.account.buyLimitUsage.get(itemId), nowSec);
        put(o, "limitLeft", left);
    }

    private static void addBucket(JsonObject o, String prefix, PriceStore.Bucket b) {
        put(o, prefix + "High", b == null ? null : b.avgHighPrice);
        put(o, prefix + "HighVol", b == null ? null : b.highPriceVolume);
        put(o, prefix + "Low", b == null ? null : b.avgLowPrice);
        put(o, prefix + "LowVol", b == null ? null : b.lowPriceVolume);
    }

    /** The player pressed Skip on the suggestion last logged. */
    public synchronized void logSkip(long accountHash, long nowSec) {
        if (lastSid == null) {
            return;
        }
        JsonObject o = line("skip", nowSec);
        o.addProperty("sid", lastSid);
        o.addProperty("type", lastType);
        o.addProperty("itemId", lastItemId);
        store.append(accountHash, lineGson.toJson(o));
    }

    // ---------------------------------------------------------------- Grand Exchange outcomes

    /**
     * Logs what a Grand Exchange offer change means: placed (or repriced), fill, completed or cancelled.
     *
     * @param prev      the slot's previous saved offer, or null
     * @param isNew     true when the change is a new offer rather than more progress on the previous one
     * @param consistent false when the previous state cannot be trusted (login burst); nothing is logged then
     */
    public synchronized void onOfferChanged(long accountHash, int slot, SavedOffer o, SavedOffer prev,
                                            boolean isNew, boolean consistent, long nowSec) {
        GrandExchangeOfferState state = o.getState();
        if (state == null || state == GrandExchangeOfferState.EMPTY) {
            slots.remove(slot);
            return;
        }
        if (!consistent) {
            return;
        }
        boolean buy = o.getOfferStatus() == OfferStatus.BUY;
        String side = buy ? "buy" : "sell";
        boolean cancelled = state == GrandExchangeOfferState.CANCELLED_BUY || state == GrandExchangeOfferState.CANCELLED_SELL;
        boolean complete = state == GrandExchangeOfferState.BOUGHT || state == GrandExchangeOfferState.SOLD;

        if (isNew && !cancelled) {
            Integer matched = o.isWasFlipAssistantSuggestion() ? sidByItemAndSide.get(o.getItemId() + "|" + side) : null;
            Cancel cancel = recentCancels.remove(o.getItemId() + "|" + side);
            Integer sid = matched;
            JsonObject placed;
            if (cancel != null && nowSec - cancel.ts <= REPRICE_WINDOW_SECONDS) {
                sid = cancel.sid != null ? cancel.sid : matched;
                placed = offerLine("repriced", nowSec, slot, o.getItemId(), side, sid);
                placed.addProperty("oldPrice", cancel.price);
            } else {
                placed = offerLine("placed", nowSec, slot, o.getItemId(), side, sid);
            }
            placed.addProperty("price", o.getPrice());
            placed.addProperty("qty", o.getTotalQuantity());
            store.append(accountHash, lineGson.toJson(placed));
            slots.put(slot, new Tracked(sid));
        }

        Tracked tracked = slots.get(slot);
        Integer sid = tracked == null ? null : tracked.sid;

        int deltaQty = isNew || prev == null ? o.getQuantitySold() : o.getQuantitySold() - prev.getQuantitySold();
        long deltaGp = isNew || prev == null ? o.getSpent() : o.getSpent() - prev.getSpent();
        if (deltaQty > 0 && deltaGp > 0) {
            JsonObject fill = offerLine("fill", nowSec, slot, o.getItemId(), side, sid);
            fill.addProperty("deltaQty", deltaQty);
            fill.addProperty("deltaGp", deltaGp);
            fill.addProperty("totalFilled", o.getQuantitySold());
            store.append(accountHash, lineGson.toJson(fill));
            for (Runnable listener : fillListeners) {
                try {
                    listener.run();
                } catch (RuntimeException e) {
                    log.warn("a fill listener failed", e);
                }
            }
        }

        boolean stateChanged = isNew || prev == null || prev.getState() != state;
        if (complete && stateChanged) {
            store.append(accountHash, lineGson.toJson(offerLine("completed", nowSec, slot, o.getItemId(), side, sid)));
            if (chatReporter != null) {
                chatReporter.onCompleted(accountHash, o, buy);
            }
            slots.remove(slot);
        } else if (cancelled && stateChanged) {
            JsonObject c = offerLine("cancelled", nowSec, slot, o.getItemId(), side, sid);
            c.addProperty("filled", o.getQuantitySold());
            store.append(accountHash, lineGson.toJson(c));
            recentCancels.put(o.getItemId() + "|" + side, new Cancel(nowSec, o.getPrice(), sid));
            if (chatReporter != null) {
                chatReporter.onCancelled(o, buy);
            }
            slots.remove(slot);
        }
    }

    private JsonObject offerLine(String ev, long nowSec, int slot, int itemId, String side, Integer sid) {
        JsonObject o = line(ev, nowSec);
        o.addProperty("slot", slot);
        o.addProperty("itemId", itemId);
        o.addProperty("side", side);
        put(o, "sid", sid);
        return o;
    }

    // ---------------------------------------------------------------- reading

    /** The account's suggestion log lines, oldest first. Reads the log file: call it off the UI and client threads. */
    public List<String> readLogLines(long accountHash) {
        return store.read(accountHash);
    }

    // ---------------------------------------------------------------- export

    /**
     * Writes exports/flip-assistant-export-yyyyMMdd-HHmmss.jsonl: the suggestion log lines tagged "src":"log",
     * then the account's transactions tagged "src":"tx".
     *
     * @return the written file's path as text, or null when writing failed
     */
    public String export(long accountHash, long nowSec) {
        if (!developerLogging.getAsBoolean()) {
            return null; // the export is a developer feature
        }
        return export(accountHash, nowSec, ZoneId.systemDefault());
    }

    String export(long accountHash, long nowSec, ZoneId zone) {
        List<String> out = exportLines(accountHash);
        String name = "flip-assistant-export-"
                + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(zone).format(Instant.ofEpochSecond(nowSec))
                + ".jsonl";
        return store.writeExport(name, out);
    }

    List<String> exportLines(long accountHash) {
        List<String> out = new ArrayList<>();
        for (String raw : store.read(accountHash)) {
            try {
                JsonElement parsed = new JsonParser().parse(raw);
                if (parsed.isJsonObject()) {
                    out.add(lineGson.toJson(tagged("log", parsed.getAsJsonObject())));
                }
            } catch (JsonParseException e) {
                log.warn("skipping unreadable suggestion log line", e);
            }
        }
        for (Transaction t : store.transactions(accountHash)) {
            out.add(lineGson.toJson(tagged("tx", gson.toJsonTree(t).getAsJsonObject())));
        }
        return out;
    }

    private static JsonObject tagged(String src, JsonObject body) {
        JsonObject o = new JsonObject();
        o.addProperty("src", src);
        for (Map.Entry<String, JsonElement> e : body.entrySet()) {
            o.add(e.getKey(), e.getValue());
        }
        return o;
    }

    // ---------------------------------------------------------------- helpers

    private static JsonObject line(String ev, long nowSec) {
        JsonObject o = new JsonObject();
        o.addProperty("v", SCHEMA_VERSION);
        o.addProperty("ev", ev);
        o.addProperty("ts", nowSec);
        return o;
    }

    private static void put(JsonObject o, String key, Number value) {
        if (value == null) {
            o.add(key, JsonNull.INSTANCE);
        } else {
            o.addProperty(key, value);
        }
    }
}
