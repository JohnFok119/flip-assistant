package com.flipassistant.log;

import com.flipassistant.engine.EngineOverloads;
import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Horizon;
import com.flipassistant.engine.ReasonCode;
import com.flipassistant.engine.Settings;
import com.flipassistant.engine.Slot;
import com.flipassistant.local.EngineAdapter;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.SavedOffer;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionType;
import com.flipassistant.model.Transaction;
import com.flipassistant.prices.PriceStore;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Before;
import org.junit.Test;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class SuggestionLoggerTest {

    private static final long HASH = 8_765_432_109_876L;
    private static final String DISPLAY_NAME = "Zezima The Great";
    private static final int WHIP = 4151;
    private static final long T0 = 1_700_000_000L;

    /** In-memory store, like LocalTradeTracker's in-memory constructor: nothing touches the disk. */
    private static final class MemoryStore implements SuggestionLogger.Store {
        final Map<Long, List<String>> lines = new HashMap<>();
        final List<Transaction> transactions = new ArrayList<>();
        final Map<String, List<String>> exports = new HashMap<>();

        @Override
        public void append(long accountHash, String line) {
            lines.computeIfAbsent(accountHash, k -> new ArrayList<>()).add(line);
        }

        @Override
        public List<String> read(long accountHash) {
            return lines.getOrDefault(accountHash, Collections.emptyList());
        }

        @Override
        public List<Transaction> transactions(long accountHash) {
            return transactions;
        }

        @Override
        public String writeExport(String fileName, List<String> exportLines) {
            exports.put(fileName, exportLines);
            return "exports/" + fileName;
        }
    }

    private final Gson gson = RuneLiteAPI.GSON;
    private MemoryStore store;
    private PriceStore prices;
    private SuggestionLogger logger;

    @Before
    public void setUp() {
        store = new MemoryStore();
        prices = new PriceStore();
        prices.putMapping(Map.of(WHIP, new PriceStore.ItemMapping(WHIP, "Abyssal whip", true, 70, 0, 0, 0, "")));
        prices.putLatest(Map.of(WHIP, new PriceStore.Latest(1_500_000, T0 - 30L, 1_480_000, T0 - 60L)));
        prices.putFiveMinute(Map.of(WHIP, new PriceStore.Bucket(T0, 1_495_000, 12, 1_481_000, 9)));
        prices.putOneHour(Map.of(WHIP, new PriceStore.Bucket(T0, 1_490_000, 100, 1_470_000, 80)));
        logger = new SuggestionLogger(store, gson, prices, null, () -> true);
    }

    // ---------------------------------------------------------------- helpers

    private List<JsonObject> lines() {
        List<JsonObject> out = new ArrayList<>();
        for (String s : store.read(HASH)) {
            out.add(new JsonParser().parse(s).getAsJsonObject());
        }
        return out;
    }

    private JsonObject last() {
        List<JsonObject> l = lines();
        return l.get(l.size() - 1);
    }

    private static Suggestion suggestion(int id, SuggestionType type, int item, long price, int qty) {
        Suggestion s = new Suggestion();
        s.setId(id);
        s.setType(type);
        s.setItemId(item);
        s.setPrice(price);
        s.setQuantity(qty);
        s.setName("Abyssal whip");
        return s;
    }

    private static EngineAdapter.Computation computation(int id, com.flipassistant.engine.SuggestionType type,
                                                         int item, long price, long qty) {
        com.flipassistant.engine.Suggestion engine = new com.flipassistant.engine.Suggestion(type, item, price, qty,
                Horizon.QUICK, 45_000, 0.75, 0.8, ReasonCode.BEST_CANDIDATE);
        Map<Integer, BuyLimitUsage> usage = new HashMap<>();
        usage.put(item, new BuyLimitUsage(20, T0 - 100));
        Account account = new Account(10_000_000L, List.of(Slot.empty(), Slot.empty()), Collections.emptyList(), usage, 1, 8);
        Settings settings = new Settings(com.flipassistant.engine.RiskLevel.MEDIUM, Horizon.QUICK, 0, 0.0, false,
                false, Collections.emptySet(), null, null, null, Collections.emptySet(), Collections.emptySet(),
                allShadow(), Collections.emptySet(), false);
        return new EngineAdapter.Computation(id, T0, engine, account, settings, 15);
    }

    private static com.flipassistant.engine.GuardModes allShadow() {
        com.flipassistant.engine.GuardModes m = com.flipassistant.engine.GuardModes.defaults();
        for (com.flipassistant.engine.GuardModes.Guard g : com.flipassistant.engine.GuardModes.Guard.values()) {
            m = m.with(g, com.flipassistant.engine.GuardMode.SHADOW);
        }
        return m;
    }

    private void showBuy(int id, long price, int qty, long now) {
        logger.logSuggestion(HASH, suggestion(id, SuggestionType.BUY, WHIP, price, qty),
                computation(id, com.flipassistant.engine.SuggestionType.BUY, WHIP, price, qty), now);
    }

    private static SavedOffer offer(GrandExchangeOfferState state, int item, long price, int total, int sold, boolean suggested) {
        SavedOffer o = new SavedOffer();
        o.setState(state);
        o.setItemId(item);
        o.setPrice(price);
        o.setTotalQuantity(total);
        o.setQuantitySold(sold);
        o.setSpent(price * sold);
        o.setWasFlipAssistantSuggestion(suggested);
        return o;
    }

    private void change(int slot, SavedOffer o, SavedOffer prev, boolean isNew, long now) {
        logger.onOfferChanged(HASH, slot, o, prev, isNew, true, now);
    }

    // ---------------------------------------------------------------- suggestion lines

    @Test
    public void sameSuggestionTwiceIsOneLine() {
        showBuy(1, 1_481_000, 5, T0);
        showBuy(2, 1_481_000, 5, T0 + 10);
        assertEquals(1, lines().size());
        // a changed price or quantity writes a new line
        showBuy(3, 1_482_000, 5, T0 + 20);
        showBuy(4, 1_482_000, 6, T0 + 30);
        assertEquals(3, lines().size());
    }

    @Test
    public void buyLineCarriesGuardModesAndInputs() {
        com.flipassistant.engine.ItemHistory h = new com.flipassistant.engine.ItemHistory(1.5, -2.0, 200, 150, 160L, null);
        com.flipassistant.engine.ItemHistory nature = new com.flipassistant.engine.ItemHistory(0.5, 5.0, 100, 100, 200L, null);
        com.flipassistant.engine.Market market = new com.flipassistant.engine.Market(T0, List.of(
                com.flipassistant.engine.ItemMarket.builder(WHIP).history(h).guidePrice(1_400_000L).build(),
                com.flipassistant.engine.ItemMarket.builder(561).history(nature).build()));
        EngineAdapter.Computation base = computation(1, com.flipassistant.engine.SuggestionType.BUY, WHIP, 1_481_000, 5);
        EngineAdapter.Computation c = new EngineAdapter.Computation(1, T0, base.suggestion, base.account,
                base.settings, 15, market);
        logger.logSuggestion(HASH, suggestion(1, SuggestionType.BUY, WHIP, 1_481_000, 5), c, T0);
        JsonObject guards = last().getAsJsonObject("guards");
        assertNotNull(guards);
        JsonObject modes = guards.getAsJsonObject("modes");
        for (String g : new String[]{"G1", "G2", "G3", "G4", "G5", "G6", "G7"}) {
            assertEquals("shadow", modes.get(g).getAsString());
        }
        JsonObject in = guards.getAsJsonObject("inputs");
        assertEquals(1.5, in.get("spreadNoisePct").getAsDouble(), 0.0);
        assertEquals(-2.0, in.get("trend7dPct").getAsDouble(), 0.0);
        assertEquals(200, in.get("samples5m").getAsInt());
        assertEquals(150, in.get("samples1h").getAsInt());
        assertEquals(1_400_000L, in.get("guidePrice").getAsLong());
        assertEquals(5.0, in.get("natureTrend7dPct").getAsDouble(), 0.0);
        assertEquals(200L, in.get("natureInstabuy").getAsLong());
    }

    @Test
    public void buyLineCarriesGuardVerdicts() {
        com.flipassistant.engine.ItemHistory h = new com.flipassistant.engine.ItemHistory(1.5, -2.0, 200, 150, 160L, null);
        com.flipassistant.engine.Market market = new com.flipassistant.engine.Market(T0, List.of(
                com.flipassistant.engine.ItemMarket.builder(WHIP).history(h).build()));
        EngineAdapter.Computation base = computation(1, com.flipassistant.engine.SuggestionType.BUY, WHIP, 1_481_000, 5);
        EngineAdapter.Computation c = new EngineAdapter.Computation(1, T0, base.suggestion, base.account,
                base.settings, 15, market);
        logger.logSuggestion(HASH, suggestion(1, SuggestionType.BUY, WHIP, 1_481_000, 5), c, T0);
        JsonObject verdicts = last().getAsJsonObject("guards").getAsJsonObject("verdicts");
        // net margin 45000 / (1481000 x 5) = 0.61%: below the 1.5% noise, and a thin margin
        assertEquals("block", verdicts.get("G1").getAsString());
        assertEquals("resize", verdicts.get("G2").getAsString());
        assertEquals(0.25, verdicts.get("G2factor").getAsDouble(), 1e-9);
        // trend -2.0 passes G3; no alch data in this fixture, so G4 is unknown; the highAlch input is written
        assertEquals("pass", verdicts.get("G3").getAsString());
        assertEquals("unknown", verdicts.get("G4").getAsString());
        assertTrue(last().getAsJsonObject("guards").getAsJsonObject("inputs").has("highAlch"));
    }

    @Test
    public void modifyLineHasNoGuardVerdicts() {
        logger.logSuggestion(HASH, suggestion(1, SuggestionType.BUY, WHIP, 1_481_000, 5),
                computation(1, com.flipassistant.engine.SuggestionType.MODIFY, WHIP, 1_481_000, 5), T0);
        JsonObject guards = last().getAsJsonObject("guards");
        assertNotNull(guards.getAsJsonObject("modes"));
        assertNotNull(guards.getAsJsonObject("inputs"));
        JsonObject verdicts = guards.getAsJsonObject("verdicts");
        assertFalse(verdicts.has("G1"));
        assertFalse(verdicts.has("G2"));
        assertFalse(verdicts.has("G2factor"));
    }

    @Test
    public void buyLineWithoutHistoryWritesNullInputs() {
        showBuy(1, 1_481_000, 5, T0);
        JsonObject in = last().getAsJsonObject("guards").getAsJsonObject("inputs");
        assertTrue(in.get("spreadNoisePct").isJsonNull());
        assertTrue(in.get("guidePrice").isJsonNull());
        assertTrue(in.get("natureInstabuy").isJsonNull());
    }

    private EngineAdapter.Computation modifyComputation(com.flipassistant.engine.GuardMode g5, Long avgBuy,
                                                        ReasonCode exit) {
        com.flipassistant.engine.Suggestion engine = new com.flipassistant.engine.Suggestion(
                com.flipassistant.engine.SuggestionType.MODIFY, WHIP, 900_000, 5, Horizon.QUICK, 0, 0.75, 0.8,
                ReasonCode.OFFER_WAITING_TOO_LONG, 0, exit, null);
        Slot sell = EngineOverloads.offer(WHIP, false, 1_500_000, 5, 0, T0 - 7200, 1.0, false).withAvgBuyPrice(avgBuy);
        Account account = new Account(10_000_000L, List.of(sell, Slot.empty()), Collections.emptyList(),
                new HashMap<>(), 1, 8);
        Settings settings = new Settings(com.flipassistant.engine.RiskLevel.MEDIUM, Horizon.QUICK, 0, 0.0, false,
                false, Collections.emptySet(), null, null, null, Collections.emptySet(), Collections.emptySet(),
                allShadow().with(com.flipassistant.engine.GuardModes.Guard.G5, g5),
                Collections.emptySet(), false);
        return new EngineAdapter.Computation(1, T0, engine, account, settings, 15,
                new com.flipassistant.engine.Market(T0, List.of(
                        com.flipassistant.engine.ItemMarket.builder(WHIP).build())));
    }

    @Test
    public void sellModifyLineCarriesG5VerdictAndInputs() {
        logger.logSuggestion(HASH, suggestion(1, SuggestionType.SELL, WHIP, 900_000, 5),
                modifyComputation(com.flipassistant.engine.GuardMode.SHADOW, 1_000_000L, null), T0);
        JsonObject g = last().getAsJsonObject("guards");
        assertEquals("block", g.getAsJsonObject("verdicts").get("G5").getAsString());
        assertEquals(1_000_000L, g.getAsJsonObject("inputs").get("avgBuy").getAsLong());
        assertTrue(g.getAsJsonObject("inputs").get("exitReason").isJsonNull());
    }

    @Test
    public void sellModifyLineOnACutPathPassesG5AndNamesTheExit() {
        logger.logSuggestion(HASH, suggestion(1, SuggestionType.SELL, WHIP, 900_000, 5),
                modifyComputation(com.flipassistant.engine.GuardMode.ON, 1_000_000L, ReasonCode.CUT_LOSS_DEEP_DROP), T0);
        JsonObject g = last().getAsJsonObject("guards");
        assertEquals("pass", g.getAsJsonObject("verdicts").get("G5").getAsString());
        assertEquals("cut_loss_deep_drop", g.getAsJsonObject("inputs").get("exitReason").getAsString());
    }

    @Test
    public void sellModifyLineWithG5OffHasNoG5Verdict() {
        logger.logSuggestion(HASH, suggestion(1, SuggestionType.SELL, WHIP, 900_000, 5),
                modifyComputation(com.flipassistant.engine.GuardMode.OFF, 1_000_000L, null), T0);
        JsonObject g = last().getAsJsonObject("guards");
        assertFalse(g.getAsJsonObject("verdicts").has("G5"));
        assertFalse(g.getAsJsonObject("inputs").has("avgBuy"));
    }

    private EngineAdapter.Computation modifyWith(List<Slot> slots) {
        EngineAdapter.Computation b = modifyComputation(com.flipassistant.engine.GuardMode.ON, 1_000_000L, null);
        return new EngineAdapter.Computation(1, T0, b.suggestion,
                new Account(10_000_000L, slots, Collections.emptyList(), new HashMap<>(), 1, 8),
                b.settings, 15, b.market);
    }

    @Test
    public void modifyWithABuySlotOfTheSameItemGetsNoG5() {
        Slot sell = EngineOverloads.offer(WHIP, false, 1_500_000, 5, 0, T0 - 7200, 1.0, false).withAvgBuyPrice(1_000_000L);
        Slot buy = EngineOverloads.offer(WHIP, true, 1_000_000, 5, 0, T0 - 7200, 1.0, false);
        logger.logSuggestion(HASH, suggestion(1, SuggestionType.SELL, WHIP, 900_000, 5),
                modifyWith(List.of(sell, buy)), T0);
        assertFalse(last().getAsJsonObject("guards").getAsJsonObject("verdicts").has("G5"));
    }

    @Test
    public void modifyWithTwoSellSlotsOfTheSameItemGetsNoG5() {
        Slot a = EngineOverloads.offer(WHIP, false, 1_500_000, 5, 0, T0 - 7200, 1.0, false).withAvgBuyPrice(1_000_000L);
        Slot b = EngineOverloads.offer(WHIP, false, 1_600_000, 5, 0, T0 - 7200, 1.0, false).withAvgBuyPrice(1_100_000L);
        logger.logSuggestion(HASH, suggestion(1, SuggestionType.SELL, WHIP, 900_000, 5),
                modifyWith(List.of(a, b)), T0);
        assertFalse(last().getAsJsonObject("guards").getAsJsonObject("verdicts").has("G5"));
    }

    @Test
    public void buyLineCarriesG6VerdictAndGap() {
        com.flipassistant.engine.Market market = new com.flipassistant.engine.Market(T0, List.of(
                com.flipassistant.engine.ItemMarket.builder(WHIP).guidePrice(1_400_000L).build()));
        EngineAdapter.Computation base = computation(1, com.flipassistant.engine.SuggestionType.BUY, WHIP, 1_481_000, 5);
        EngineAdapter.Computation c = new EngineAdapter.Computation(1, T0, base.suggestion, base.account,
                base.settings, 15, market);
        logger.logSuggestion(HASH, suggestion(1, SuggestionType.BUY, WHIP, 1_481_000, 5), c, T0);
        JsonObject v = last().getAsJsonObject("guards").getAsJsonObject("verdicts");
        assertEquals("warn", v.get("G6").getAsString());
        assertEquals((1_481_000 / 1_400_000.0 - 1) * 100.0, v.get("G6gapPct").getAsDouble(), 1e-9);
    }

    @Test
    public void buyLineCarriesG7VerdictFillPAndWaitStats() {
        java.util.Map<Integer, com.flipassistant.engine.WaitStats.WaitStat> stats = new HashMap<>();
        stats.put(WHIP, new com.flipassistant.engine.WaitStats.WaitStat(0.5, 0.7, 0.9, 3.0, 1.5, 800));
        com.flipassistant.engine.Market market = new com.flipassistant.engine.Market(T0, List.of(
                com.flipassistant.engine.ItemMarket.builder(WHIP).build()),
                new com.flipassistant.engine.WaitStats(stats));
        EngineAdapter.Computation base = computation(1, com.flipassistant.engine.SuggestionType.BUY, WHIP, 1_481_000, 5);
        EngineAdapter.Computation c = new EngineAdapter.Computation(1, T0, base.suggestion, base.account,
                base.settings, 15, market);
        logger.logSuggestion(HASH, suggestion(1, SuggestionType.BUY, WHIP, 1_481_000, 5), c, T0);
        JsonObject guards = last().getAsJsonObject("guards");
        // the computation is Quick, so the fill chance read is p_1h = 0.5, below the minimum
        assertEquals("block", guards.getAsJsonObject("verdicts").get("G7").getAsString());
        JsonObject in = guards.getAsJsonObject("inputs");
        assertEquals(0.5, in.get("fillP").getAsDouble(), 0.0);
        JsonObject ws = in.getAsJsonObject("waitStats");
        assertEquals(0.5, ws.get("p1h").getAsDouble(), 0.0);
        assertEquals(0.7, ws.get("p8h").getAsDouble(), 0.0);
        assertEquals(0.9, ws.get("p24h").getAsDouble(), 0.0);
        assertEquals(3.0, ws.get("medianHours").getAsDouble(), 0.0);
        assertEquals(1.5, ws.get("medianNetMarginPct").getAsDouble(), 0.0);
        assertEquals(800, ws.get("samples").getAsInt());
    }

    @Test
    public void buyLineWithoutWaitStatsWritesUnknownG7AndNulls() {
        showBuy(1, 1_481_000, 5, T0);
        JsonObject guards = last().getAsJsonObject("guards");
        assertEquals("unknown", guards.getAsJsonObject("verdicts").get("G7").getAsString());
        assertTrue(guards.getAsJsonObject("inputs").get("fillP").isJsonNull());
        assertTrue(guards.getAsJsonObject("inputs").get("waitStats").isJsonNull());
    }

    @Test
    public void buyLineWithoutGuideWritesUnknownAndNullGap() {
        showBuy(1, 1_481_000, 5, T0);
        JsonObject v = last().getAsJsonObject("guards").getAsJsonObject("verdicts");
        assertEquals("unknown", v.get("G6").getAsString());
        assertTrue(v.get("G6gapPct").isJsonNull());
    }

    @Test
    public void suggestionLineHasEveryField() {
        showBuy(7, 1_481_000, 5, T0);
        JsonObject o = last();
        assertEquals(1, o.get("v").getAsInt());
        assertEquals("suggestion", o.get("ev").getAsString());
        assertEquals(T0, o.get("ts").getAsLong());
        assertEquals(7, o.get("sid").getAsInt());
        assertEquals("buy", o.get("type").getAsString());
        assertEquals(WHIP, o.get("itemId").getAsInt());
        assertEquals(1_481_000L, o.get("price").getAsLong());
        assertEquals(5, o.get("qty").getAsInt());
        assertEquals("quick", o.get("horizon").getAsString());
        assertEquals("medium", o.get("risk").getAsString());
        assertEquals(15, o.get("timeframeMin").getAsInt());
        assertEquals(45_000L, o.get("expectedProfit").getAsLong());
        assertEquals(0.75, o.get("expectedCycleHours").getAsDouble(), 1e-9);
        assertEquals(0.8, o.get("confidence").getAsDouble(), 1e-9);
        assertEquals("best_candidate", o.get("reason").getAsString());
        assertEquals(1_500_000, o.get("latestHigh").getAsInt());
        assertEquals(T0 - 30L, o.get("latestHighTime").getAsLong());
        assertEquals(1_480_000, o.get("latestLow").getAsInt());
        assertEquals(T0 - 60L, o.get("latestLowTime").getAsLong());
        assertEquals(1_495_000, o.get("m5High").getAsInt());
        assertEquals(12, o.get("m5HighVol").getAsInt());
        assertEquals(1_481_000, o.get("m5Low").getAsInt());
        assertEquals(9, o.get("m5LowVol").getAsInt());
        assertEquals(1_490_000, o.get("h1High").getAsInt());
        assertEquals(100, o.get("h1HighVol").getAsInt());
        assertEquals(1_470_000, o.get("h1Low").getAsInt());
        assertEquals(80, o.get("h1LowVol").getAsInt());
        assertEquals(70, o.get("buyLimit").getAsInt());
        assertEquals(50, o.get("limitLeft").getAsInt()); // 70 limit, 20 used in the open window
        assertEquals(10_000_000L, o.get("cash").getAsLong());
        assertEquals(8, o.get("freeSlots").getAsInt()); // 8 total, the 2 listed slots are empty
        assertEquals(1, o.get("reservedSlots").getAsInt());
    }

    @Test
    public void skipLineNamesTheLastSuggestion() {
        showBuy(7, 1_481_000, 5, T0);
        logger.logSkip(HASH, T0 + 5);
        JsonObject o = last();
        assertEquals("skip", o.get("ev").getAsString());
        assertEquals(1, o.get("v").getAsInt());
        assertEquals(T0 + 5, o.get("ts").getAsLong());
        assertEquals(7, o.get("sid").getAsInt());
        assertEquals("buy", o.get("type").getAsString());
        assertEquals(WHIP, o.get("itemId").getAsInt());
    }

    @Test
    public void sessionLinesUseTheLocalAccountIdOnly() {
        logger.startSession(HASH, 3, T0);
        logger.startSession(HASH, 3, T0 + 1); // a world hop: no second start
        logger.endSession(T0 + 60);
        List<JsonObject> l = lines();
        assertEquals(2, l.size());
        assertEquals("session_start", l.get(0).get("ev").getAsString());
        assertEquals(3, l.get(0).get("acct").getAsInt());
        assertEquals("session_end", l.get(1).get("ev").getAsString());
        assertEquals(T0 + 60, l.get(1).get("ts").getAsLong());
        assertEquals(1, l.get(1).get("v").getAsInt());
    }

    // ---------------------------------------------------------------- offer lines

    @Test
    public void placedFillCompletedShapes() {
        showBuy(5, 1_481_000, 10, T0);
        SavedOffer placed = offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 10, 0, true);
        change(2, placed, null, true, T0 + 10);
        JsonObject p = last();
        assertEquals("placed", p.get("ev").getAsString());
        assertEquals(1, p.get("v").getAsInt());
        assertEquals(T0 + 10, p.get("ts").getAsLong());
        assertEquals(2, p.get("slot").getAsInt());
        assertEquals(WHIP, p.get("itemId").getAsInt());
        assertEquals("buy", p.get("side").getAsString());
        assertEquals(5, p.get("sid").getAsInt());
        assertEquals(1_481_000L, p.get("price").getAsLong());
        assertEquals(10, p.get("qty").getAsInt());

        SavedOffer half = offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 10, 4, true);
        change(2, half, placed, false, T0 + 60);
        JsonObject f = last();
        assertEquals("fill", f.get("ev").getAsString());
        assertEquals(4, f.get("deltaQty").getAsInt());
        assertEquals(4 * 1_481_000L, f.get("deltaGp").getAsLong());
        assertEquals(4, f.get("totalFilled").getAsInt());
        assertEquals(5, f.get("sid").getAsInt());
        assertEquals("buy", f.get("side").getAsString());

        SavedOffer done = offer(GrandExchangeOfferState.BOUGHT, WHIP, 1_481_000, 10, 10, true);
        change(2, done, half, false, T0 + 120);
        List<JsonObject> l = lines();
        JsonObject fill2 = l.get(l.size() - 2);
        JsonObject completed = l.get(l.size() - 1);
        assertEquals("fill", fill2.get("ev").getAsString());
        assertEquals(6, fill2.get("deltaQty").getAsInt());
        assertEquals(10, fill2.get("totalFilled").getAsInt());
        assertEquals("completed", completed.get("ev").getAsString());
        assertEquals(2, completed.get("slot").getAsInt());
        assertEquals(5, completed.get("sid").getAsInt());
    }

    @Test
    public void sellSideAndCancelShape() {
        SavedOffer placed = offer(GrandExchangeOfferState.SELLING, WHIP, 1_500_000, 3, 0, false);
        change(0, placed, null, true, T0);
        JsonObject p = last();
        assertEquals("sell", p.get("side").getAsString());
        assertTrue(p.get("sid").isJsonNull());

        SavedOffer cancelled = offer(GrandExchangeOfferState.CANCELLED_SELL, WHIP, 1_500_000, 3, 1, false);
        change(0, cancelled, placed, false, T0 + 30);
        List<JsonObject> l = lines();
        assertEquals("fill", l.get(l.size() - 2).get("ev").getAsString());
        JsonObject c = l.get(l.size() - 1);
        assertEquals("cancelled", c.get("ev").getAsString());
        assertEquals(1, c.get("filled").getAsInt());
        assertEquals("sell", c.get("side").getAsString());
        assertEquals(0, c.get("slot").getAsInt());
    }

    @Test
    public void inconsistentChangesAreNotLogged() {
        SavedOffer placed = offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 10, 0, false);
        logger.onOfferChanged(HASH, 0, placed, null, true, false, T0);
        assertTrue(lines().isEmpty());
    }

    @Test
    public void cancelThenSameOfferWithinFiveMinutesIsRepriced() {
        SavedOffer first = offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 10, 0, false);
        change(1, first, null, true, T0);
        SavedOffer cancelled = offer(GrandExchangeOfferState.CANCELLED_BUY, WHIP, 1_481_000, 10, 0, false);
        change(1, cancelled, first, false, T0 + 100);

        SavedOffer second = offer(GrandExchangeOfferState.BUYING, WHIP, 1_483_000, 10, 0, false);
        change(1, second, cancelled, true, T0 + 100 + SuggestionLogger.REPRICE_WINDOW_SECONDS);
        JsonObject r = last();
        assertEquals("repriced", r.get("ev").getAsString());
        assertEquals(1_481_000L, r.get("oldPrice").getAsLong());
        assertEquals(1_483_000L, r.get("price").getAsLong());
        assertEquals(10, r.get("qty").getAsInt());
        assertEquals("buy", r.get("side").getAsString());
    }

    @Test
    public void cancelThenSameOfferAfterFiveMinutesIsAFreshPlacement() {
        SavedOffer first = offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 10, 0, false);
        change(1, first, null, true, T0);
        SavedOffer cancelled = offer(GrandExchangeOfferState.CANCELLED_BUY, WHIP, 1_481_000, 10, 0, false);
        change(1, cancelled, first, false, T0 + 100);

        SavedOffer second = offer(GrandExchangeOfferState.BUYING, WHIP, 1_483_000, 10, 0, false);
        change(1, second, cancelled, true, T0 + 100 + SuggestionLogger.REPRICE_WINDOW_SECONDS + 1);
        assertEquals("placed", last().get("ev").getAsString());
    }

    @Test
    public void otherSideOrItemIsNotARepricing() {
        SavedOffer first = offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 10, 0, false);
        change(1, first, null, true, T0);
        SavedOffer cancelled = offer(GrandExchangeOfferState.CANCELLED_BUY, WHIP, 1_481_000, 10, 0, false);
        change(1, cancelled, first, false, T0 + 10);

        SavedOffer sell = offer(GrandExchangeOfferState.SELLING, WHIP, 1_500_000, 10, 0, false);
        change(2, sell, null, true, T0 + 20);
        assertEquals("placed", last().get("ev").getAsString());

        SavedOffer other = offer(GrandExchangeOfferState.BUYING, 11802, 5_000_000, 1, 0, false);
        change(3, other, null, true, T0 + 30);
        assertEquals("placed", last().get("ev").getAsString());
    }

    // ---------------------------------------------------------------- sid linking

    @Test
    public void sidLinksOnlyWhenTheOfferMatchedTheSuggestion() {
        showBuy(9, 1_481_000, 10, T0);
        SavedOffer matched = offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 10, 0, true);
        change(0, matched, null, true, T0 + 5);
        assertEquals(9, last().get("sid").getAsInt());

        SavedOffer unmatched = offer(GrandExchangeOfferState.BUYING, WHIP, 1_470_000, 10, 0, false);
        change(1, unmatched, null, true, T0 + 6);
        assertTrue(last().get("sid").isJsonNull());
        SavedOffer unmatchedFill = offer(GrandExchangeOfferState.BUYING, WHIP, 1_470_000, 10, 2, false);
        change(1, unmatchedFill, unmatched, false, T0 + 7);
        assertTrue(last().get("sid").isJsonNull());
    }

    @Test
    public void flaggedOfferWithNoLoggedSuggestionHasNullSid() {
        SavedOffer o = offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 10, 0, true);
        change(0, o, null, true, T0);
        assertTrue(last().get("sid").isJsonNull());
    }

    @Test
    public void repricedKeepsTheOriginalSid() {
        showBuy(9, 1_481_000, 10, T0);
        SavedOffer first = offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 10, 0, true);
        change(0, first, null, true, T0 + 5);
        SavedOffer cancelled = offer(GrandExchangeOfferState.CANCELLED_BUY, WHIP, 1_481_000, 10, 0, true);
        change(0, cancelled, first, false, T0 + 60);
        assertEquals(9, last().get("sid").getAsInt());

        // a new suggestion is shown in between, then the player re-prices by hand (not flagged)
        logger.logSuggestion(HASH, suggestion(10, SuggestionType.SELL, WHIP, 1_500_000, 3),
                computation(10, com.flipassistant.engine.SuggestionType.SELL, WHIP, 1_500_000, 3), T0 + 70);
        SavedOffer second = offer(GrandExchangeOfferState.BUYING, WHIP, 1_483_000, 10, 0, false);
        change(1, second, null, true, T0 + 90);
        JsonObject r = last();
        assertEquals("repriced", r.get("ev").getAsString());
        assertEquals(9, r.get("sid").getAsInt());
    }

    // ---------------------------------------------------------------- export and privacy

    private static Transaction tx(long time) {
        Transaction t = new Transaction();
        t.setId(UUID.randomUUID());
        t.setType(OfferStatus.BUY);
        t.setItemId(WHIP);
        t.setPrice(1_481_000);
        t.setQuantity(2);
        t.setBoxId(1);
        t.setAmountSpent(2 * 1_481_000L);
        t.setTimestamp(Instant.ofEpochSecond(time));
        t.setConsistent(true);
        return t;
    }

    @Test
    public void exportMergesAndTagsBothSources() {
        showBuy(1, 1_481_000, 5, T0);
        logger.logSkip(HASH, T0 + 1);
        store.transactions.add(tx(T0 + 2));

        String path = logger.export(HASH, 1_700_003_661L, ZoneOffset.UTC);
        assertEquals("exports/flip-assistant-export-20231114-231421.jsonl", path);
        List<String> out = store.exports.get("flip-assistant-export-20231114-231421.jsonl");
        assertNotNull(out);
        assertEquals(3, out.size());
        for (int i = 0; i < 2; i++) {
            JsonObject o = new JsonParser().parse(out.get(i)).getAsJsonObject();
            assertEquals("log", o.get("src").getAsString());
            assertEquals(1, o.get("v").getAsInt());
        }
        assertEquals("suggestion", new JsonParser().parse(out.get(0)).getAsJsonObject().get("ev").getAsString());
        JsonObject t = new JsonParser().parse(out.get(2)).getAsJsonObject();
        assertEquals("tx", t.get("src").getAsString());
        assertEquals(WHIP, t.get("itemId").getAsInt());
        assertEquals(2, t.get("quantity").getAsInt());
    }

    @Test
    public void noLineHoldsTheDisplayNameOrTheAccountHash() {
        logger.startSession(HASH, 4, T0);
        showBuy(1, 1_481_000, 5, T0 + 1);
        SavedOffer placed = offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 5, 0, true);
        change(0, placed, null, true, T0 + 2);
        change(0, offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 5, 5, true), placed, false, T0 + 3);
        change(0, offer(GrandExchangeOfferState.BOUGHT, WHIP, 1_481_000, 5, 5, true),
                offer(GrandExchangeOfferState.BUYING, WHIP, 1_481_000, 5, 5, true), false, T0 + 4);
        logger.logSkip(HASH, T0 + 5);
        logger.endSession(T0 + 6);
        store.transactions.add(tx(T0 + 3));

        List<String> all = new ArrayList<>(store.read(HASH));
        all.addAll(logger.exportLines(HASH));
        assertFalse(all.isEmpty());
        for (String line : all) {
            assertFalse(line, line.contains(DISPLAY_NAME));
            assertFalse(line, line.contains(String.valueOf(HASH)));
            assertTrue(line, line.contains("\"v\":1") || line.contains("\"src\":\"tx\""));
        }
    }

    @Test
    public void theLoadingPricesWaitIsNotLogged() {
        logger.startSession(HASH, 4, T0);
        int before = lines().size();
        Suggestion loading = suggestion(7, SuggestionType.WAIT, 0, 0, 0);
        loading.setName("");
        loading.setMessage(Suggestion.LOADING_PRICES_MESSAGE);

        logger.logSuggestion(HASH, loading, null, T0 + 1);

        assertEquals(before, lines().size());
    }

    @Test
    public void anOrdinaryWaitIsStillLogged() {
        logger.startSession(HASH, 4, T0);
        int before = lines().size();
        Suggestion wait = suggestion(8, SuggestionType.WAIT, 0, 0, 0);
        wait.setMessage("Nothing worth flipping right now");

        logger.logSuggestion(HASH, wait, null, T0 + 1);

        assertEquals(before + 1, lines().size());
    }
}
