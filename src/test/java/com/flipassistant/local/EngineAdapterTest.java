package com.flipassistant.local;

import com.flipassistant.engine.EngineOverloads;
import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Holding;
import com.flipassistant.engine.Horizon;
import com.flipassistant.engine.ItemMarket;
import com.flipassistant.engine.Market;
import com.flipassistant.engine.ReasonCode;
import com.flipassistant.engine.Settings;
import com.flipassistant.engine.Slot;
import com.flipassistant.engine.SuggestionEngine;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.RiskLevel;
import com.flipassistant.model.SavedOffer;
import com.flipassistant.model.StatusOfferList;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionType;
import com.flipassistant.prices.PriceStore;
import com.flipassistant.prices.WikiPriceClient;
import com.flipassistant.ui.graph.model.Data;
import net.runelite.api.GrandExchangeOfferState;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class EngineAdapterTest {

    private static final long NOW = 1_000_000L;
    private static final int WHIP = 4151;

    // ---------------------------------------------------------------- helpers

    private static Offer buy(int item, long price, int total, int traded, boolean active) {
        return new Offer(OfferStatus.BUY, item, price, total, price * traded, traded, 0, active, false);
    }

    private static Offer sell(int item, long price, int total, int traded, boolean active) {
        return new Offer(OfferStatus.SELL, item, price, total, price * traded, traded, 0, active, false);
    }

    private static StatusOfferList offers(Map<Integer, Offer> bySlot) {
        StatusOfferList list = new StatusOfferList();
        bySlot.forEach(list::set);
        return list;
    }

    private static Account account(Market market, long gp, Map<Integer, Long> uncollected, StatusOfferList offers,
                                   List<SavedOffer> saved, Set<Integer> uncollectedSlots, List<Holding> held,
                                   boolean members) {
        return EngineAdapterOverloads.buildAccount(market, gp, uncollected, offers, saved, uncollectedSlots, held,
                Collections.<Integer, BuyLimitUsage>emptyMap(), 1, members, NOW);
    }

    private static Market emptyMarket() {
        return new Market(NOW, Collections.<ItemMarket>emptyList());
    }

    private static PriceStore storeWithWhip() {
        PriceStore store = new PriceStore();
        Map<Integer, PriceStore.ItemMapping> mapping = new HashMap<>();
        mapping.put(WHIP, new PriceStore.ItemMapping(WHIP, "Abyssal whip", true, 70, 0, 0, 0, "x.png"));
        store.putMapping(mapping);
        Map<Integer, PriceStore.Latest> latest = new HashMap<>();
        latest.put(WHIP, new PriceStore.Latest(1100, NOW - 60, 1000, NOW - 90));
        store.putLatest(latest);
        Map<Integer, PriceStore.Bucket> hour = new HashMap<>();
        hour.put(WHIP, new PriceStore.Bucket(NOW - 3600, 1090, 1000, 1010, 1000));
        store.putOneHour(hour);
        return store;
    }

    private static com.flipassistant.engine.Suggestion engineSuggestion(
            com.flipassistant.engine.SuggestionType type, int item, long price, long qty, long profit, double hours,
            ReasonCode reason) {
        return new com.flipassistant.engine.Suggestion(type, item, price, qty, Horizon.QUICK, profit, hours, 1.0, reason);
    }

    // ---------------------------------------------------------------- horizon and settings

    @Test
    public void timeframeAtOrBelow30MinutesIsQuickOtherwiseSwing() {
        assertEquals(Horizon.QUICK, EngineAdapter.horizonFor(5));
        assertEquals(Horizon.QUICK, EngineAdapter.horizonFor(30));
        assertEquals(Horizon.SWING, EngineAdapter.horizonFor(31));
        assertEquals(Horizon.SWING, EngineAdapter.horizonFor(240));
    }

    @Test
    public void onlyTheLongValueMapsToLongAndSavedValuesKeepTheirMeaning() {
        assertEquals(Horizon.LONG, EngineAdapter.horizonFor(EngineAdapter.LONG_TIMEFRAME_MINUTES));
        // every older saved value, including a day and the old slider's longest, still means Swing
        assertEquals(Horizon.SWING, EngineAdapter.horizonFor(120));
        assertEquals(Horizon.SWING, EngineAdapter.horizonFor(480));
        assertEquals(Horizon.SWING, EngineAdapter.horizonFor(1440));
        assertEquals(Horizon.SWING, EngineAdapter.horizonFor(EngineAdapter.LONG_TIMEFRAME_MINUTES + 1));
        assertEquals(Horizon.QUICK, EngineAdapter.horizonFor(5));
    }

    @Test
    public void settingsMapFromPreferences() {
        Settings s = EngineAdapterOverloads.buildSettings(120, RiskLevel.HIGH, 25_000L, true, true,
                Arrays.asList(1, 2));
        assertEquals(Horizon.SWING, s.horizon);
        assertEquals(com.flipassistant.engine.RiskLevel.HIGH, s.risk);
        assertEquals(25_000L, s.minProfit);
        assertTrue(s.f2pOnly);
        assertTrue(s.sellOnly);
        assertEquals(new HashSet<>(Arrays.asList(1, 2)), s.blockedItemIds);

        Settings d = EngineAdapterOverloads.buildSettings(5, RiskLevel.LOW, null, false, false, Collections.<Integer>emptyList());
        assertEquals(Horizon.QUICK, d.horizon);
        assertEquals(com.flipassistant.engine.RiskLevel.LOW, d.risk);
        assertEquals(0L, d.minProfit);
        assertEquals(com.flipassistant.engine.RiskLevel.MEDIUM, EngineAdapter.toEngineRisk(null));
    }

    // ---------------------------------------------------------------- account

    @Test
    public void cashIsInventoryGpPlusUncollectedCoins() {
        Map<Integer, Long> uncollected = new HashMap<>();
        uncollected.put(995, 500L);
        uncollected.put(WHIP, 3L);
        Account a = account(emptyMarket(), 1_000, uncollected, new StatusOfferList(),
                null, Collections.<Integer>emptySet(), Collections.<Holding>emptyList(), true);
        assertEquals(1_500, a.cash);
        assertEquals(1, a.reservedSlots);
        assertEquals(8, a.totalSlots);
    }

    @Test
    public void slotsComeFromOffersSavedTimesAndUncollectedFlags() {
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(0, buy(WHIP, 100, 50, 10, true));
        bySlot.put(1, sell(2, 300, 20, 5, true));
        bySlot.put(2, buy(3, 50, 10, 10, false));          // finished buy
        bySlot.put(3, buy(4, 70, 50, 20, false));          // cancelled with 20 of 50 filled
        List<SavedOffer> saved = new ArrayList<>(Collections.<SavedOffer>nCopies(8, null));
        SavedOffer s0 = new SavedOffer();
        s0.setPlacedTimeSec(NOW - 7_200);
        s0.setExpectedFillHours(0.5);
        s0.setLastFillTimeSec(NOW - 90);
        saved.set(0, s0);

        Account a = account(emptyMarket(), 0, null, offers(bySlot), saved,
                new HashSet<>(Arrays.asList(2, 3)), Collections.<Holding>emptyList(), true);

        assertEquals(8, a.slots.size());
        Slot s = a.slots.get(0);
        assertFalse(s.empty);
        assertTrue(s.buy);
        assertEquals(WHIP, s.itemId);
        assertEquals(100, s.price);
        assertEquals(50, s.quantity);
        assertEquals(10, s.filledQuantity);
        assertEquals(NOW - 7_200, s.placedTimeSec);
        assertEquals(0.5, s.expectedFillHours, 1e-9);
        assertFalse(s.hasUncollected);
        assertTrue(s.isActive());
        assertFalse(s.finished);
        assertEquals(NOW - 90, s.lastFillSec);

        assertFalse(a.slots.get(1).buy);
        assertFalse(a.slots.get(1).finished);
        assertEquals(5, a.slots.get(1).filledQuantity);

        assertTrue(a.slots.get(2).hasUncollected);
        assertFalse(a.slots.get(2).isActive());
        assertTrue(a.slots.get(2).finished);

        // a cancelled offer is not waiting to fill: quantity is what it filled
        Slot cancelled = a.slots.get(3);
        assertEquals(20, cancelled.quantity);
        assertFalse(cancelled.isActive());
        assertTrue(cancelled.finished);
        assertTrue(cancelled.hasUncollected);

        assertTrue(a.slots.get(4).empty);
        assertEquals(4, a.freeSlots());
    }

    @Test
    public void slotWithNoSavedTimeIsTreatedAsPlacedNowAndNeverRepriced() {
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(0, buy(WHIP, 100, 50, 0, true));
        Account a = account(emptyMarket(), 0, null, offers(bySlot), null,
                Collections.<Integer>emptySet(), Collections.<Holding>emptyList(), true);
        assertEquals(NOW, a.slots.get(0).placedTimeSec);
        assertEquals(Double.MAX_VALUE, a.slots.get(0).expectedFillHours, 0);
    }

    @Test
    public void slotWithNoSavedEstimateUsesTheEnginesFillTime() {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(0, buy(WHIP, 100, 50, 0, true));
        Account a = account(market, 0, null, offers(bySlot), null,
                Collections.<Integer>emptySet(), Collections.<Holding>emptyList(), true);
        // 50 / (0.25 * 1000 low-side volume)
        assertEquals(0.2, a.slots.get(0).expectedFillHours, 1e-9);
    }

    @Test
    public void holdingsExcludeUnitsAlreadyInSellOffers() {
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(0, sell(2, 300, 20, 5, true));   // 15 of item 2 still to sell
        bySlot.put(1, sell(8, 100, 10, 0, true));   // all of item 8 is in an offer
        List<Holding> tracked = Arrays.asList(
                new Holding(2, 30, 250), new Holding(7, 5, 40), new Holding(8, 10, 90));

        Account a = account(emptyMarket(), 0, null, offers(bySlot), null,
                Collections.<Integer>emptySet(), tracked, true);

        Map<Integer, Holding> held = new HashMap<>();
        a.held.forEach(h -> held.put(h.itemId, h));
        assertEquals(2, held.size());
        assertEquals(15, held.get(2).quantity);
        assertEquals(250, held.get(2).buyPrice);
        assertEquals(5, held.get(7).quantity);
        assertNull(held.get(8));
    }

    @Test
    public void freeToPlayAccountHasThreeSlots() {
        Account a = account(emptyMarket(), 0, null, new StatusOfferList(), null,
                Collections.<Integer>emptySet(), Collections.<Holding>emptyList(), false);
        assertEquals(3, a.totalSlots);
        assertEquals(3, a.slots.size());
        assertEquals(3, a.freeSlots());
    }

    @Test
    public void buyLimitUsageIsPassedThrough() {
        Map<Integer, BuyLimitUsage> usage = new HashMap<>();
        usage.put(WHIP, new BuyLimitUsage(40, NOW - 100));
        Account a = EngineAdapterOverloads.buildAccount(emptyMarket(), 0, null, new StatusOfferList(), null,
                Collections.<Integer>emptySet(), Collections.<Holding>emptyList(), usage, 0, true, NOW);
        assertEquals(40, a.buyLimitUsage.get(WHIP).unitsBought);
    }

    @Test
    public void sellOfferCarriesTheAverageBuyFromHoldingsOrTheLastSold() {
        LocalTradeTracker tracker = new LocalTradeTracker(new com.google.gson.Gson());
        tracker.recordBuy(1L, WHIP, 10, 1_000, NOW);   // held: avg 100
        tracker.recordBuy(1L, 2, 5, 250, NOW);         // sold out below: last sold avg 50
        tracker.recordSell(1L, 2, 5);
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(0, sell(WHIP, 120, 10, 0, true));
        bySlot.put(1, sell(2, 60, 5, 0, true));
        bySlot.put(2, sell(999, 60, 5, 0, true));
        bySlot.put(3, buy(WHIP, 90, 5, 0, true));
        Account a = EngineAdapterOverloads.buildAccount(emptyMarket(), 0, null, offers(bySlot), null,
                Collections.<Integer>emptySet(), Collections.<Holding>emptyList(),
                Collections.<Integer, BuyLimitUsage>emptyMap(), 0, true, NOW, tracker.averageBuyPrices(1L));
        assertEquals(Long.valueOf(100), a.slots.get(0).avgBuyPrice);
        assertEquals(Long.valueOf(50), a.slots.get(1).avgBuyPrice);
        assertNull(a.slots.get(2).avgBuyPrice);
        assertNull(a.slots.get(3).avgBuyPrice);
    }

    // ---------------------------------------------------------------- market

    @Test
    public void marketComesFromThePriceStore() {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        ItemMarket m = market.get(WHIP);
        assertNotNull(m);
        assertTrue(m.members);
        assertEquals(Long.valueOf(70), m.buyLimit);
        assertEquals(Long.valueOf(1100), m.latestHigh);
        assertEquals(NOW - 60, m.latestHighTimeSec);
        assertEquals(Long.valueOf(1000), m.latestLow);
        assertEquals(Long.valueOf(1090), m.avgHigh1h);
        assertEquals(Long.valueOf(1010), m.avgLow1h);
        assertEquals(1000, m.highPriceVolume1h);
        assertEquals(1000, m.lowPriceVolume1h);
        assertNull(m.price24hAgo);
    }

    @Test
    public void itemWithoutLatestPricesIsLeftOutOfTheMarket() {
        PriceStore store = new PriceStore();
        Map<Integer, PriceStore.ItemMapping> mapping = new HashMap<>();
        mapping.put(5, new PriceStore.ItemMapping(5, "Thing", false, null, 0, 0, 0, "x"));
        store.putMapping(mapping);
        assertNull(EngineAdapter.buildMarket(store, NOW).get(5));
    }

    @Test
    public void itemPriceUsesQuickEnginePricesAndIsNullWithoutData() {
        ItemMarket m = EngineAdapter.toItemMarket(storeWithWhip(), WHIP);
        com.flipassistant.model.ItemPrice p = EngineAdapter.itemPrice(m, "");
        assertEquals(1011, p.getBuyPrice());   // max(latest low 1000, 1h avg low 1010) + 1
        assertEquals(1089, p.getSellPrice());  // min(latest high 1100, 1h avg high 1090) - 1
        assertEquals("", p.getMessage());
        assertNull(EngineAdapter.itemPrice(EngineAdapter.toItemMarket(new PriceStore(), 99), ""));
    }

    // ---------------------------------------------------------------- engine -> model suggestion

    private static List<Slot> slotsWithOneOfferAt(int index, Slot slot) {
        List<Slot> slots = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            slots.add(i == index ? slot : Slot.empty());
        }
        return slots;
    }

    @Test
    public void buyMapsToFirstFreeSlotWithNameAndSecondsDuration() {
        List<Slot> slots = slotsWithOneOfferAt(0, EngineOverloads.offer(2, true, 10, 5, 0, NOW, 1, false));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.BUY, WHIP, 1001, 100, 7_700, 0.8,
                        ReasonCode.BEST_CANDIDATE),
                slots, storeWithWhip(), 9, NOW);

        assertEquals(SuggestionType.BUY, s.getType());
        assertEquals(1, s.getBoxId());
        assertEquals(WHIP, s.getItemId());
        assertEquals(1001, s.getPrice());
        assertEquals(100, s.getQuantity());
        assertEquals("Abyssal whip", s.getName());
        assertEquals(9, s.getId());
        // the likely numbers, with the full projection in the message
        assertEquals(3_850.0, s.getExpectedProfit(), 1e-9);
        assertEquals(3.5 * 0.8 * 3600, s.getExpectedDuration(), 1e-6);   // seconds
        assertTrue(s.getMessage(), s.getMessage().startsWith("Up to 7,700 if all of it sells<br>"));
        // the tooltip divides by the cost of the whole buy, so it needs the profit of the whole buy
        assertEquals(7_700.0, s.getFullProfit(), 1e-9);
        assertFalse(s.getMessage().isEmpty());
        assertFalse(s.isHold());
        assertTrue(s.getBankItems().isEmpty());
        assertNull(s.getGraphData());
        assertEquals(NOW, s.getTimeIssued().getEpochSecond());
    }

    @Test
    public void sellMapsToFirstFreeSlot() {
        List<Slot> slots = slotsWithOneOfferAt(0, EngineOverloads.offer(2, true, 10, 5, 0, NOW, 1, false));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.SELL, WHIP, 1099, 15, 900, 0.1,
                        ReasonCode.SELL_HELD),
                slots, storeWithWhip(), 1, NOW);
        assertEquals(SuggestionType.SELL, s.getType());
        assertEquals(1, s.getBoxId());
        assertEquals(15, s.getQuantity());
    }

    @Test
    public void modifyMapsToTheSlotAndTheSide() {
        List<Slot> slots = slotsWithOneOfferAt(3, EngineOverloads.offer(WHIP, true, 900, 50, 10, NOW - 9_000, 0.5, false));
        Suggestion buyMod = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.MODIFY, WHIP, 1001, 40, 3_000, 0.5,
                        ReasonCode.OFFER_WAITING_TOO_LONG),
                slots, storeWithWhip(), 1, NOW);
        assertEquals(SuggestionType.MODIFY_BUY, buyMod.getType());
        assertEquals(3, buyMod.getBoxId());
        assertEquals(1001, buyMod.getPrice());

        List<Slot> sellSlots = slotsWithOneOfferAt(5, EngineOverloads.offer(WHIP, false, 1200, 50, 10, NOW - 9_000, 0.5, false));
        Suggestion sellMod = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.MODIFY, WHIP, 1099, 40, 3_000, 0.5,
                        ReasonCode.OFFER_WAITING_TOO_LONG),
                sellSlots, storeWithWhip(), 1, NOW);
        assertEquals(SuggestionType.MODIFY_SELL, sellMod.getType());
        assertEquals(5, sellMod.getBoxId());
    }

    @Test
    public void abortMapsToTheActiveBuySlot() {
        List<Slot> slots = slotsWithOneOfferAt(2, EngineOverloads.offer(WHIP, true, 900, 50, 10, NOW, 0.5, false));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.ABORT, WHIP, 900, 40, 0, 0,
                        ReasonCode.ABORT_FAILS_FILTERS),
                slots, storeWithWhip(), 1, NOW);
        assertEquals(SuggestionType.ABORT, s.getType());
        assertEquals(2, s.getBoxId());
        assertEquals(WHIP, s.getItemId());
        assertEquals("Abyssal whip", s.getName());
    }

    @Test
    public void collectMapsToWaitWithTheSlotAndAMessage() {
        List<Slot> slots = slotsWithOneOfferAt(4, EngineOverloads.offer(WHIP, true, 900, 50, 50, NOW, 0.5, true));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.COLLECT, WHIP, 900, 50, 0, 0,
                        ReasonCode.COLLECT_READY),
                slots, storeWithWhip(), 1, NOW);
        assertEquals(SuggestionType.WAIT, s.getType());
        assertEquals(4, s.getBoxId());
        assertEquals("Collect your finished offer in slot 5", s.getMessage());
        assertEquals("", s.getName());   // never null: Suggestion.equals compares names
        assertTrue(s.isCollectNeeded());
    }

    @Test
    public void collectMessagesSayWhyTheCollectComesFirst() {
        List<Slot> slots = slotsWithOneOfferAt(2, EngineOverloads.offer(WHIP, false, 900, 50, 50, NOW, 0.5, true, true));
        assertEquals("Collect slot 3 first to free a slot", EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.COLLECT, WHIP, 900, 50, 0, 0,
                        ReasonCode.COLLECT_FREE_SLOT), slots, storeWithWhip(), 1, NOW).getMessage());
        assertEquals("Collect slot 3 first: the items to sell are in it", EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.COLLECT, WHIP, 900, 50, 0, 0,
                        ReasonCode.COLLECT_FOR_SELL), slots, storeWithWhip(), 1, NOW).getMessage());
        com.flipassistant.engine.Suggestion funds = new com.flipassistant.engine.Suggestion(
                com.flipassistant.engine.SuggestionType.COLLECT, WHIP, 900, 50, Horizon.QUICK, 0, 0, 1.0,
                ReasonCode.COLLECT_FOR_FUNDS, 95_832);
        Suggestion model = EngineAdapterOverloads.toModelSuggestion(funds, slots, storeWithWhip(), 1, NOW);
        assertEquals("Collect 95,832 gp first to fund the buy", model.getMessage());
        assertEquals(2, model.getBoxId());
        assertTrue(model.isCollectNeeded());
    }

    @Test
    public void collectFindsOnlyAFinishedSlot() {
        // an active part-filled slot with uncollected items is not the one to collect
        List<Slot> slots = new ArrayList<>(slotsWithOneOfferAt(0, EngineOverloads.offer(WHIP, true, 900, 50, 10, NOW, 0.5, true, false)));
        slots.set(3, EngineOverloads.offer(WHIP, true, 900, 50, 50, NOW, 0.5, true, true));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.COLLECT, WHIP, 900, 50, 0, 0,
                        ReasonCode.COLLECT_READY), slots, storeWithWhip(), 1, NOW);
        assertEquals(3, s.getBoxId());
    }

    // ---- projected profit on every card

    private static Map<Integer, Long> avgBuy(long price) {
        Map<Integer, Long> m = new HashMap<>();
        m.put(WHIP, price);
        return m;
    }

    @Test
    public void sellProjectsProfitFromTheAverageBuyPrice() {
        List<Slot> slots = slotsWithOneOfferAt(0, EngineOverloads.offer(2, true, 10, 5, 0, NOW, 1, false));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.SELL, WHIP, 1099, 15, 12_345, 0.1,
                        ReasonCode.SELL_HELD),
                slots, storeWithWhip(), 1, NOW, avgBuy(900));
        // (1099 - 900) x 15 - tax 21 x 15
        assertEquals(2_670.0, s.getExpectedProfit(), 1e-9);
        assertEquals(0.1 * 3600, s.getExpectedDuration(), 1e-9);
    }

    @Test
    public void sellWithNoKnownBuyPriceHasNoProfitLine() {
        List<Slot> slots = slotsWithOneOfferAt(0, EngineOverloads.offer(2, true, 10, 5, 0, NOW, 1, false));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.SELL, WHIP, 1099, 15, 12_345, 0.1,
                        ReasonCode.SELL_HELD),
                slots, storeWithWhip(), 1, NOW, Collections.<Integer, Long>emptyMap());
        assertNull(s.getExpectedProfit());
        assertNull(s.getExpectedDuration());
    }

    @Test
    public void modifySellProjectsTheRemainingQuantityAtTheNewPrice() {
        List<Slot> sellSlots = slotsWithOneOfferAt(5, EngineOverloads.offer(WHIP, false, 1200, 50, 10, NOW - 9_000, 0.5, false));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.MODIFY, WHIP, 1099, 40, 3_000, 0.5,
                        ReasonCode.OFFER_WAITING_TOO_LONG),
                sellSlots, storeWithWhip(), 1, NOW, avgBuy(900));
        assertEquals(SuggestionType.MODIFY_SELL, s.getType());
        assertEquals((1099 - 900) * 40.0 - 21 * 40.0, s.getExpectedProfit(), 1e-9);
        assertEquals(0.5 * 3600, s.getExpectedDuration(), 1e-9);
    }

    @Test
    public void modifyBuyShowsTheLikelyProfitAndTime() {
        List<Slot> slots = slotsWithOneOfferAt(3, EngineOverloads.offer(WHIP, true, 900, 50, 10, NOW - 9_000, 0.5, false));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.MODIFY, WHIP, 1001, 40, 3_000, 0.5,
                        ReasonCode.OFFER_WAITING_TOO_LONG),
                slots, storeWithWhip(), 1, NOW, Collections.<Integer, Long>emptyMap());
        assertEquals(SuggestionType.MODIFY_BUY, s.getType());
        assertEquals(1_500.0, s.getExpectedProfit(), 1e-9);
        assertEquals(3.5 * 0.5 * 3600, s.getExpectedDuration(), 1e-6);
    }

    @Test
    public void abortShowsTheLossIfTheOfferWereKept() {
        // quick sell price is min(1100, 1090) - 1 = 1089, tax 21: a buy at 1100 would lose 32 each on 40 units
        List<Slot> slots = slotsWithOneOfferAt(2, EngineOverloads.offer(WHIP, true, 1100, 50, 10, NOW, 0.5, false));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.ABORT, WHIP, 1100, 40, 0, 0,
                        ReasonCode.ABORT_FAILS_FILTERS),
                slots, storeWithWhip(), 1, NOW, Collections.<Integer, Long>emptyMap());
        assertEquals((1089 - 21 - 1100) * 40.0, s.getExpectedProfit(), 1e-9);
        assertNull(s.getExpectedDuration());
    }

    @Test
    public void abortOfABuyThatWouldStillProfitShowsNoLoss() {
        List<Slot> slots = slotsWithOneOfferAt(2, EngineOverloads.offer(WHIP, true, 900, 50, 10, NOW, 0.5, false));
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.ABORT, WHIP, 900, 40, 0, 0,
                        ReasonCode.ABORT_FAILS_FILTERS),
                slots, storeWithWhip(), 1, NOW, Collections.<Integer, Long>emptyMap());
        assertNull(s.getExpectedProfit());
    }

    @Test
    public void collectShowsTheRealisedProfitOfFinishedSells() {
        List<Slot> slots = slotsWithOneOfferAt(4, EngineOverloads.offer(WHIP, false, 1200, 50, 50, NOW, 0.5, true, true));
        com.flipassistant.engine.Suggestion collect = engineSuggestion(
                com.flipassistant.engine.SuggestionType.COLLECT, WHIP, 1200, 50, 0, 0, ReasonCode.COLLECT_READY);
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(collect, slots, storeWithWhip(), 1, NOW, avgBuy(900));
        // (1200 - 900) x 50 - tax 24 x 50
        assertEquals(13_800.0, s.getExpectedProfit(), 1e-9);
        assertNull(s.getExpectedDuration());
        assertTrue(s.isCollectNeeded());
    }

    @Test
    public void collectOfOnlyBuysOrUnknownSellsShowsNoProfit() {
        List<Slot> buySlot = slotsWithOneOfferAt(4, EngineOverloads.offer(WHIP, true, 900, 50, 50, NOW, 0.5, true, true));
        com.flipassistant.engine.Suggestion collect = engineSuggestion(
                com.flipassistant.engine.SuggestionType.COLLECT, WHIP, 900, 50, 0, 0, ReasonCode.COLLECT_READY);
        assertNull(EngineAdapterOverloads.toModelSuggestion(collect, buySlot, storeWithWhip(), 1, NOW, avgBuy(800))
                .getExpectedProfit());
        List<Slot> sellSlot = slotsWithOneOfferAt(4, EngineOverloads.offer(WHIP, false, 1200, 50, 50, NOW, 0.5, true, true));
        assertNull(EngineAdapterOverloads.toModelSuggestion(collect, sellSlot, storeWithWhip(), 1, NOW,
                Collections.<Integer, Long>emptyMap()).getExpectedProfit());
    }

    @Test
    public void buyShowsTheLikelyProfit() {
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.BUY, WHIP, 1001, 100, 7_700, 0.8,
                        ReasonCode.BEST_CANDIDATE),
                slotsWithOneOfferAt(0, Slot.empty()), storeWithWhip(), 1, NOW, Collections.<Integer, Long>emptyMap());
        assertEquals(3_850.0, s.getExpectedProfit(), 1e-9);
    }

    @Test
    public void onlyCollectSetsCollectNeeded() {
        List<Slot> slots = slotsWithOneOfferAt(0, EngineOverloads.offer(2, true, 10, 5, 0, NOW, 1, false));
        assertFalse(EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.BUY, WHIP, 1001, 100, 7_700, 0.8,
                        ReasonCode.BEST_CANDIDATE), slots, storeWithWhip(), 1, NOW).isCollectNeeded());
        assertFalse(EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.SELL, WHIP, 1099, 15, 900, 0.1,
                        ReasonCode.SELL_HELD), slots, storeWithWhip(), 1, NOW).isCollectNeeded());
        assertFalse(EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.WAIT, 0, 0, 0, 0, 0, ReasonCode.NOTHING_TO_DO),
                slots, storeWithWhip(), 1, NOW).isCollectNeeded());
    }

    @Test
    public void waitMapsToWait() {
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.WAIT, 0, 0, 0, 0, 0, ReasonCode.NOTHING_TO_DO),
                slotsWithOneOfferAt(0, Slot.empty()), storeWithWhip(), 1, NOW);
        assertEquals(SuggestionType.WAIT, s.getType());
        assertTrue(s.isWaitSuggestion());
        assertEquals("", s.getName());
        assertEquals("Nothing worth flipping right now", s.getMessage());
    }

    @Test
    public void unknownItemNameFallsBackToItemId() {
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(
                engineSuggestion(com.flipassistant.engine.SuggestionType.BUY, 777, 10, 5, 1, 0.1, ReasonCode.BEST_CANDIDATE),
                slotsWithOneOfferAt(0, Slot.empty()), new PriceStore(), 1, NOW);
        assertEquals("Item 777", s.getName());
    }

    // ---------------------------------------------------------------- whole path

    @Test
    public void storeToEngineToModelGivesABuyForALiquidItem() {
        PriceStore store = storeWithWhip();
        Market market = EngineAdapter.buildMarket(store, NOW);
        Settings settings = EngineAdapterOverloads.buildSettings(5, RiskLevel.MEDIUM, 0L, false, false,
                Collections.<Integer>emptyList());
        Account a = EngineAdapterOverloads.buildAccount(market, 10_000_000L, null, new StatusOfferList(), null,
                Collections.<Integer>emptySet(), Collections.<Holding>emptyList(),
                Collections.<Integer, BuyLimitUsage>emptyMap(), 0, true, NOW);

        com.flipassistant.engine.Suggestion engine = EngineOverloads.suggest(market, a, settings);
        Suggestion s = EngineAdapterOverloads.toModelSuggestion(engine, a.slots, store, 1, NOW);

        assertEquals(SuggestionType.BUY, s.getType());
        assertEquals(WHIP, s.getItemId());
        assertEquals(0, s.getBoxId());
        assertEquals(1011, s.getPrice());   // max(latest low 1000, 1h avg low 1010) + 1
        // buy limit 70 caps the quantity
        assertEquals(70, s.getQuantity());
    }

    @Test
    public void holdingsFromTheTrackerProduceASell() {
        PriceStore store = storeWithWhip();
        Market market = EngineAdapter.buildMarket(store, NOW);
        Settings settings = EngineAdapterOverloads.buildSettings(5, RiskLevel.MEDIUM, 0L, false, false,
                Collections.<Integer>emptyList());
        Account a = account(market, 0, null, new StatusOfferList(), null, Collections.<Integer>emptySet(),
                Collections.singletonList(new Holding(WHIP, 20, 900)), true);

        Suggestion s = EngineAdapterOverloads.toModelSuggestion(EngineOverloads.suggest(market, a, settings), a.slots, store, 1, NOW);

        assertEquals(SuggestionType.SELL, s.getType());
        assertEquals(WHIP, s.getItemId());
        assertEquals(20, s.getQuantity());
    }

    // ---------------------------------------------------------------- units inside a running buy

    private static com.flipassistant.engine.Suggestion engineSuggestionFor(Account a, Market market) {
        Settings settings = EngineAdapterOverloads.buildSettings(5, RiskLevel.MEDIUM, 0L, false, true,
                Collections.<Integer>emptyList());
        return EngineOverloads.suggest(market, a, settings);
    }

    private static Account accountWithBuyInSlot0(Market market, boolean active, int heldUnits) {
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(0, buy(WHIP, 900, 128, 24, active));
        Map<Integer, Long> waiting = new HashMap<>();
        waiting.put(0, 24L);
        return EngineAdapterOverloads.buildAccount(market, 0, null, offers(bySlot), null,
                Collections.singleton(0), Collections.singletonList(new Holding(WHIP, heldUnits, 900)),
                Collections.<Integer, BuyLimitUsage>emptyMap(), 0, true, NOW,
                Collections.<Integer, Long>emptyMap(), waiting);
    }

    @Test
    public void unitsInsideARunningPartFilledBuyAreNotSoldOrCollected() {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Account a = accountWithBuyInSlot0(market, true, 24);
        assertTrue(a.held.isEmpty());
        assertEquals(com.flipassistant.engine.SuggestionType.WAIT, engineSuggestionFor(a, market).type);
    }

    @Test
    public void theSameOfferCancelledGivesItsUnitsAsSellable() {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Account a = accountWithBuyInSlot0(market, false, 24);
        assertEquals(24, a.held.get(0).quantity);
        com.flipassistant.engine.Suggestion s = engineSuggestionFor(a, market);
        assertEquals(com.flipassistant.engine.SuggestionType.COLLECT, s.type);
        assertEquals(ReasonCode.COLLECT_FOR_SELL, s.reason);
    }

    @Test
    public void aRunningBuyPlusOlderInventoryUnitsDoesNotSellTheItemAtAll() {
        // newer rule: while a buy of the item runs, no sell and no collect for it, whatever is held
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Account a = EngineAdapterOverloads.buildAccount(market, 0, null, offers(singleBuy()), null,
                Collections.singleton(0), Collections.singletonList(new Holding(WHIP, 30, 900)),
                Collections.<Integer, BuyLimitUsage>emptyMap(), 0, true, NOW,
                Collections.<Integer, Long>emptyMap(), Collections.singletonMap(0, 24L));
        assertEquals(6, a.held.get(0).quantity);
        assertEquals(com.flipassistant.engine.SuggestionType.WAIT, engineSuggestionFor(a, market).type);
    }

    private static Map<Integer, Offer> singleBuy() {
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(0, buy(WHIP, 900, 128, 24, true));
        return bySlot;
    }

    @Test
    public void restartedRunningBuyWithEmptyUncollectedTrackingIsNotSoldOrCollected() {
        // live case: tracking is empty after a restart, OfferCredit counted all 189 filled units as held
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(7, buy(WHIP, 669, 1430, 189, true));
        Account a = EngineAdapterOverloads.buildAccount(market, 0, null, offers(bySlot), null,
                Collections.<Integer>emptySet(), Collections.singletonList(new Holding(WHIP, 189, 669)),
                Collections.<Integer, BuyLimitUsage>emptyMap(), 0, true, NOW,
                Collections.<Integer, Long>emptyMap(), Collections.<Integer, Long>emptyMap());
        assertEquals(189, a.held.get(0).quantity);
        com.flipassistant.engine.SuggestionType t = engineSuggestionFor(a, market).type;
        assertFalse(t == com.flipassistant.engine.SuggestionType.SELL);
        assertFalse(t == com.flipassistant.engine.SuggestionType.COLLECT);
    }

    // ---------------------------------------------------------------- graph data

    @Test
    public void graphDataHasHourFiveMinuteAndLatestSeriesAndNoPredictions() {
        List<WikiPriceClient.TimeseriesPoint> hour = new ArrayList<>();
        long hourStart = (NOW / 3600) * 3600;
        hour.add(new WikiPriceClient.TimeseriesPoint(hourStart - 7_200, 1100, 10, 1000, 20));
        hour.add(new WikiPriceClient.TimeseriesPoint(hourStart - 3_600, null, 0, 1010, 5));
        hour.add(new WikiPriceClient.TimeseriesPoint(hourStart, 1120, 3, 1020, 4)); // current hour: left out
        List<WikiPriceClient.TimeseriesPoint> five = new ArrayList<>();
        five.add(new WikiPriceClient.TimeseriesPoint(NOW - 600, 1105, 2, 1005, 1));
        five.add(new WikiPriceClient.TimeseriesPoint(NOW - 300, 1110, 1, null, 0));

        Data d = EngineAdapter.buildGraphData(WHIP, "Abyssal whip", new PriceStore.Latest(1115, NOW - 10, 1008, NOW - 20),
                five, hour, 1001, 1099, hourStart + 1_800);

        assertNotNull(d);
        assertEquals(WHIP, d.itemId);
        assertEquals("Abyssal whip", d.name);
        assertEquals(1001, d.buyPrice);
        assertEquals(1099, d.sellPrice);
        // 1h series: two completed hours; the second has no high price
        assertEquals(2, d.low1hTimes.length);
        assertEquals(1, d.high1hTimes.length);
        assertEquals(1100, d.high1hPrices[0]);
        // 5m series
        assertEquals(2, d.high5mTimes.length);
        assertEquals(1, d.low5mTimes.length);
        // latest
        assertEquals(1, d.lowLatestTimes.length);
        assertEquals(1008, d.lowLatestPrices[0]);
        assertEquals(1115, d.highLatestPrices[0]);
        // volumes line up with the series
        assertEquals(2, d.volume1hTimes.length);
        assertEquals(20, d.volume1hLows[0]);
        assertEquals(2, d.volume5mTimes.length);
    }

    @Test
    public void graphDataIsNullWithoutACompletedHour() {
        assertNull(EngineAdapter.buildGraphData(WHIP, "x", null, Collections.<WikiPriceClient.TimeseriesPoint>emptyList(),
                Collections.<WikiPriceClient.TimeseriesPoint>emptyList(), 1, 2, NOW));
    }

    // ---------------------------------------------------------------- placed time

    private static SavedOffer saved(GrandExchangeOfferState state) {
        SavedOffer o = new SavedOffer();
        o.setItemId(WHIP);
        o.setPrice(100);
        o.setTotalQuantity(50);
        o.setState(state);
        return o;
    }

    @Test
    public void placedTimeIsSetWhenASlotGoesFromEmptyToActive() {
        SavedOffer prev = saved(GrandExchangeOfferState.EMPTY);
        SavedOffer now = saved(GrandExchangeOfferState.BUYING);
        now.stampPlacement(prev, true, NOW, () -> 0.4, () -> 1_250L);
        assertEquals(NOW, now.getPlacedTimeSec());
        assertEquals(0.4, now.getExpectedFillHours(), 1e-9);
        assertEquals("a buy keeps the sell price aimed for", 1_250L, now.getTargetSellPrice());
    }

    @Test
    public void placedTimeIsSetForABrandNewSlotWithNoPreviousState() {
        SavedOffer now = saved(GrandExchangeOfferState.SELLING);
        now.stampPlacement(null, true, NOW, () -> 1.5, () -> 0L);
        assertEquals(NOW, now.getPlacedTimeSec());
        assertEquals(1.5, now.getExpectedFillHours(), 1e-9);
    }

    @Test
    public void placedTimeCarriesOverAsTheOfferFills() {
        SavedOffer prev = saved(GrandExchangeOfferState.BUYING);
        prev.setPlacedTimeSec(NOW - 5_000);
        prev.setExpectedFillHours(0.4);
        SavedOffer now = saved(GrandExchangeOfferState.BUYING);
        now.setQuantitySold(10);
        now.stampPlacement(prev, false, NOW, () -> {
            throw new AssertionError("must not re-estimate a known offer");
        }, () -> 9_999L);
        assertEquals(NOW - 5_000, now.getPlacedTimeSec());
        assertEquals(0.4, now.getExpectedFillHours(), 1e-9);
    }

    @Test
    public void lastFillTimeIsStampedWhenQuantitySoldRises() {
        SavedOffer prev = saved(GrandExchangeOfferState.SELLING);
        prev.setQuantitySold(6);
        prev.setLastFillTimeSec(NOW - 100);
        SavedOffer now = saved(GrandExchangeOfferState.SELLING);
        now.setQuantitySold(9);
        now.stampLastFill(prev, false, NOW);
        assertEquals(NOW, now.getLastFillTimeSec());
    }

    @Test
    public void lastFillTimeCarriesOverWhenNothingFilled() {
        SavedOffer prev = saved(GrandExchangeOfferState.SELLING);
        prev.setQuantitySold(6);
        prev.setLastFillTimeSec(NOW - 100);
        SavedOffer now = saved(GrandExchangeOfferState.SELLING);
        now.setQuantitySold(6);
        now.stampLastFill(prev, false, NOW);
        assertEquals(NOW - 100, now.getLastFillTimeSec());
    }

    @Test
    public void lastFillTimeIsZeroForAFreshOfferWithNoFill() {
        SavedOffer now = saved(GrandExchangeOfferState.SELLING);
        now.stampLastFill(saved(GrandExchangeOfferState.EMPTY), true, NOW);
        assertEquals(0, now.getLastFillTimeSec());
    }

    @Test
    public void activeOfferFirstSeenWithNoSavedTimeIsStampedNow() {
        SavedOffer prev = saved(GrandExchangeOfferState.BUYING); // placedTimeSec 0
        SavedOffer now = saved(GrandExchangeOfferState.BUYING);
        now.stampPlacement(prev, false, NOW, () -> 0.9, () -> 0L);
        assertEquals(NOW, now.getPlacedTimeSec());
        assertEquals(0.9, now.getExpectedFillHours(), 1e-9);
    }

    @Test
    public void emptyAndFinishedStatesAreNotStamped() {
        SavedOffer empty = saved(GrandExchangeOfferState.EMPTY);
        empty.stampPlacement(null, true, NOW, () -> 1.0, () -> 0L);
        assertEquals(0, empty.getPlacedTimeSec());

        SavedOffer bought = saved(GrandExchangeOfferState.BOUGHT);
        bought.stampPlacement(null, true, NOW, () -> 1.0, () -> 1_250L);
        assertEquals(0, bought.getPlacedTimeSec());
        // but a buy that filled at once still keeps the sell price it was made for
        assertEquals(1_250L, bought.getTargetSellPrice());
    }

    @Test
    public void itemMarketCarriesTheLatestFiveMinuteLowAndItsStart() {
        PriceStore store = storeWithWhip();
        Map<Integer, PriceStore.Bucket> five = new HashMap<>();
        five.put(WHIP, new PriceStore.Bucket(NOW - 300, 1100, 4, 995, 3));
        store.putFiveMinute(five);
        ItemMarket m = EngineAdapter.toItemMarket(store, WHIP);
        assertEquals(Long.valueOf(995), m.avgLow5m);
        assertEquals(NOW - 300, m.bucket5mStartSec);
        // no 5m bucket, or one without a low trade: nothing to confirm a drop with
        assertNull(EngineAdapter.toItemMarket(storeWithWhip(), WHIP).avgLow5m);
        five.put(WHIP, new PriceStore.Bucket(NOW - 300, 1100, 4, null, 0));
        PriceStore noLow = storeWithWhip();
        noLow.putFiveMinute(five);
        assertNull(EngineAdapter.toItemMarket(noLow, WHIP).avgLow5m);
    }

    @Test
    public void lastBuyFillReachesTheEngineHoldingAndTheSellSlot() {
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(0, sell(2, 300, 20, 5, true));   // 15 of item 2 in a sell offer
        List<Holding> tracked = Arrays.asList(new Holding(2, 30, 250, NOW - 500), new Holding(7, 5, 40, NOW - 90));

        Account a = account(emptyMarket(), 0, null, offers(bySlot), null,
                Collections.<Integer>emptySet(), tracked, true);

        assertEquals(NOW - 500, a.slots.get(0).lastBuyFillSec);
        for (Holding h : a.held) {
            assertEquals(h.itemId == 2 ? NOW - 500 : NOW - 90, h.lastBuyFillSec);
        }
        assertEquals(2, a.held.size());
    }

    @Test
    public void aLowPrintOlderThanTheBuyFillIsNoStopLossThroughTheAdapter() {
        PriceStore store = storeWithWhip();
        Map<Integer, PriceStore.Latest> latest = new HashMap<>();
        latest.put(WHIP, new PriceStore.Latest(1100, NOW - 60, 800, NOW - 400));  // low print 400 s old
        store.putLatest(latest);
        Map<Integer, PriceStore.Bucket> five = new HashMap<>();
        five.put(WHIP, new PriceStore.Bucket(NOW - 600, 1100, 4, 800, 3));
        store.putFiveMinute(five);
        Market market = EngineAdapter.buildMarket(store, NOW);
        // bought at 1000 only 30 s ago: the 800 print and 5m bucket both predate the fill
        Account fresh = account(market, 0, null, offers(new HashMap<Integer, Offer>()), null,
                Collections.<Integer>emptySet(), Collections.singletonList(new Holding(WHIP, 5, 1000, NOW - 30)), true);
        assertFalse(engineSuggestionFor(fresh, market).reason == ReasonCode.STOP_LOSS);
        // bought long before the print and the bucket: a confirmed drop, a stop-loss
        Account old = account(market, 0, null, offers(new HashMap<Integer, Offer>()), null,
                Collections.<Integer>emptySet(), Collections.singletonList(new Holding(WHIP, 5, 1000, NOW - 5000)), true);
        // 800 is 20% under the buy, past 3x the 5% stop-loss: a deep cut
        assertEquals(ReasonCode.CUT_LOSS_DEEP_DROP, engineSuggestionFor(old, market).reason);
        assertEquals(1089, engineSuggestionFor(old, market).price); // the market sell price, not the 801 dump price
    }

    @Test
    public void fillTimeEstimateMatchesTheEngineFormula() {
        ItemMarket m = EngineAdapter.toItemMarket(storeWithWhip(), WHIP);
        // quantity / (0.25 x hourly volume on the side that fills us)
        assertEquals(0.4, com.flipassistant.engine.ItemEvaluator.fillHours(m, true, 100), 1e-9);
        assertEquals(0.4, com.flipassistant.engine.ItemEvaluator.fillHours(m, false, 100), 1e-9);
        assertEquals(0.0, com.flipassistant.engine.ItemEvaluator.fillHours(m, true, 0), 0);
        ItemMarket noVolume = EngineAdapter.toItemMarket(new PriceStore(), 1);
        assertEquals(0.0, com.flipassistant.engine.ItemEvaluator.fillHours(noVolume, true, 100), 0);
    }
}
