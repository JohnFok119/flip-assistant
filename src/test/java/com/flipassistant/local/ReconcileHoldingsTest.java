package com.flipassistant.local;

import com.flipassistant.engine.EngineOverloads;
import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Holding;
import com.flipassistant.engine.Market;
import com.flipassistant.engine.Settings;
import com.flipassistant.engine.SuggestionEngine;
import com.flipassistant.model.AccountStatus;
import com.flipassistant.model.Inventory;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.RSItem;
import com.flipassistant.model.RiskLevel;
import com.flipassistant.model.StatusOfferList;
import com.flipassistant.prices.PriceStore;
import com.google.gson.Gson;
import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Items the player used, alched or traded outside the GE stay "held" in the tracker. What the engine may sell is
 * capped at what the player can actually have: inventory + bank + the units in the GE slots.
 */
public class ReconcileHoldingsTest {

    private static final long NOW = 1_000_000L;
    private static final long ACC = 9L;
    private static final int WHIP = 4151;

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

    private static AccountStatus status(long inventoryWhips, Map<Integer, Integer> bank) {
        AccountStatus s = new AccountStatus();
        Inventory inv = new Inventory();
        if (inventoryWhips > 0) {
            inv.add(new RSItem(WHIP, inventoryWhips));
        }
        s.setInventory(inv);
        s.setBankAvailable(bank != null);
        s.setBankInventory(bank);
        return s;
    }

    private static Account account(List<Holding> tracked, Map<Integer, Offer> bySlot, AccountStatus status) {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        StatusOfferList list = new StatusOfferList();
        bySlot.forEach(list::set);
        return EngineAdapter.buildAccount(market, 0, null, list, null, Collections.<Integer>emptySet(), tracked,
                Collections.<Integer, BuyLimitUsage>emptyMap(), 0, true, NOW, Collections.<Integer, Long>emptyMap(),
                Collections.<Integer, Long>emptyMap(), EngineAdapter.carriedUnits(status, tracked), 0L,
                EngineAdapter.bankSeen(status));
    }

    private static Settings settings() {
        return EngineAdapterOverloads.buildSettings(5, RiskLevel.MEDIUM, 0L, false, true, Collections.<Integer>emptyList());
    }

    private static Offer sell(int total, int traded, boolean active) {
        return new Offer(OfferStatus.SELL, WHIP, 1000, total, 1000L * traded, traded, 0, active, false);
    }

    private static Offer buy(int total, int traded, boolean active) {
        return new Offer(OfferStatus.BUY, WHIP, 900, total, 900L * traded, traded, 0, active, false);
    }

    @Test
    public void holdings500WithInventory120AndAnEmptyBankSell120() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 500, 900));
        Account a = account(tracked, Collections.<Integer, Offer>emptyMap(), status(120, new HashMap<Integer, Integer>()));
        assertEquals(120, a.held.get(0).quantity);
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        com.flipassistant.engine.Suggestion s = EngineOverloads.suggest(market, a, settings());
        assertEquals(com.flipassistant.engine.SuggestionType.SELL, s.type);
        assertEquals(120, s.quantity);
    }

    @Test
    public void bankUnitsCountTowardsTheCap() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 500, 900));
        Account a = account(tracked, Collections.<Integer, Offer>emptyMap(),
                status(120, Collections.singletonMap(WHIP, 300)));
        assertEquals(420, a.held.get(0).quantity);
    }

    @Test
    public void holdingsBelowWhatThePlayerHasAreLeftAlone() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 50, 900));
        Account a = account(tracked, Collections.<Integer, Offer>emptyMap(),
                status(120, Collections.singletonMap(WHIP, 300)));
        assertEquals(50, a.held.get(0).quantity);
    }

    @Test
    public void whenTheBankIsNotSeenOnlyTheInventoryCounts() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 500, 900));
        assertEquals(Long.valueOf(120), EngineAdapter.carriedUnits(status(120, null), tracked).get(WHIP));
        Account a = account(tracked, Collections.<Integer, Offer>emptyMap(), status(120, null));
        assertEquals(120, a.held.get(0).quantity);
    }

    private static com.flipassistant.engine.Suggestion suggest(Account a) {
        return EngineOverloads.suggest(EngineAdapter.buildMarket(storeWithWhip(), NOW), a, settings());
    }

    @Test
    public void bankNotSeenInventory0Tracked25SuggestsNoSell() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 25, 900));
        Account a = account(tracked, Collections.<Integer, Offer>emptyMap(), status(0, null));
        assertTrue(a.held.isEmpty());
        assertTrue(suggest(a).type != com.flipassistant.engine.SuggestionType.SELL);
    }

    @Test
    public void bankNotSeenInventory10Tracked25Sells10() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 25, 900));
        com.flipassistant.engine.Suggestion s =
                suggest(account(tracked, Collections.<Integer, Offer>emptyMap(), status(10, null)));
        assertEquals(com.flipassistant.engine.SuggestionType.SELL, s.type);
        assertEquals(10, s.quantity);
    }

    @Test
    public void bankSeenWith25Sells25() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 25, 900));
        com.flipassistant.engine.Suggestion s = suggest(account(tracked, Collections.<Integer, Offer>emptyMap(),
                status(0, Collections.singletonMap(WHIP, 25))));
        assertEquals(com.flipassistant.engine.SuggestionType.SELL, s.type);
        assertEquals(25, s.quantity);
    }

    @Test
    public void bankSeenWith0AndInventory0SuggestsNoSell() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 25, 900));
        Account a = account(tracked, Collections.<Integer, Offer>emptyMap(), status(0, new HashMap<Integer, Integer>()));
        assertTrue(suggest(a).type != com.flipassistant.engine.SuggestionType.SELL);
    }

    @Test
    public void openYourBankWaitOnlyWhenNothingElseIsSuggested() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 25, 900));
        PriceStore store = storeWithWhip();
        AccountStatus noBank = status(0, null);
        com.flipassistant.engine.Suggestion wait = EngineOverloads.suggest(
                EngineAdapter.buildMarket(store, NOW),
                account(tracked, Collections.<Integer, Offer>emptyMap(), noBank),
                EngineAdapterOverloads.buildSettings(5, RiskLevel.MEDIUM, 0L, true, true, Collections.<Integer>emptyList()));
        assertEquals(com.flipassistant.engine.SuggestionType.WAIT, wait.type);
        assertEquals("Open your bank to check Abyssal whip", EngineAdapter.openBankMessage(wait, noBank, tracked, store));
        // the bank was seen: no such message
        assertNull(EngineAdapter.openBankMessage(wait, status(0, new HashMap<Integer, Integer>()), tracked, store));
        // something else is suggested (a sell of what is carried): no such message
        AccountStatus carrying = status(10, null);
        com.flipassistant.engine.Suggestion other = suggest(
                account(tracked, Collections.<Integer, Offer>emptyMap(), carrying));
        assertEquals(com.flipassistant.engine.SuggestionType.SELL, other.type);
        assertNull(EngineAdapter.openBankMessage(other, carrying, tracked, store));
    }

    @Test
    public void unitsInFinishedSlotsCountTowardsTheCap() {
        // nothing on the player, 200 bought units waiting in a finished buy slot
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 500, 900));
        Account a = account(tracked, Collections.singletonMap(0, buy(200, 200, false)),
                status(0, new HashMap<Integer, Integer>()));
        assertEquals(200, a.held.get(0).quantity);
    }

    @Test
    public void aCancelledSellRemainderIsInTheCapButStillNotSellable() {
        // 20 on the player, 40 unsold units in the cancelled sell: owned 60, and the 40 are subtracted again
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 100, 900));
        Account a = account(tracked, Collections.singletonMap(0, sell(50, 10, false)),
                status(20, new HashMap<Integer, Integer>()));
        assertEquals(20, a.held.get(0).quantity);
    }

    @Test
    public void unitsInAnActiveSellAreNotSoldTwice() {
        // 30 still on sale and 120 on the player: 120 are free to sell, not 150
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 500, 900));
        Account a = account(tracked, Collections.singletonMap(0, sell(50, 20, true)),
                status(120, new HashMap<Integer, Integer>()));
        assertEquals(120, a.held.get(0).quantity);
    }

    @Test
    public void anItemTheTrackerHoldsButThePlayerLacksIsNotSellable() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 500, 900));
        Account a = account(tracked, Collections.<Integer, Offer>emptyMap(), status(0, new HashMap<Integer, Integer>()));
        assertTrue(a.held.isEmpty());
    }

    @Test
    public void theStoredHoldingsAreNeverReduced() {
        LocalTradeTracker tracker = new LocalTradeTracker(new Gson());
        tracker.recordBuy(ACC, WHIP, 500, 450_000, NOW);
        List<Holding> tracked = tracker.holdings(ACC);
        Account a = account(tracked, Collections.<Integer, Offer>emptyMap(), status(120, new HashMap<Integer, Integer>()));
        assertEquals(120, a.held.get(0).quantity);
        assertEquals(500, tracker.holdings(ACC).get(0).quantity);
    }

    @Test
    public void carriedUnitsAddsInventoryAndBankPerHeldItem() {
        List<Holding> tracked = Collections.singletonList(new Holding(WHIP, 500, 900));
        Map<Integer, Long> carried = EngineAdapter.carriedUnits(status(120, Collections.singletonMap(WHIP, 7)), tracked);
        assertEquals(Long.valueOf(127), carried.get(WHIP));
    }
}
