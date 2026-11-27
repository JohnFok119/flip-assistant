package com.flipassistant.local;

import com.flipassistant.engine.EngineOverloads;
import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Holding;
import com.flipassistant.engine.Market;
import com.flipassistant.engine.ReasonCode;
import com.flipassistant.engine.Settings;
import com.flipassistant.engine.SuggestionEngine;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.RiskLevel;
import com.flipassistant.model.StatusOfferList;
import com.flipassistant.prices.PriceStore;
import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * What can be read off the live GE offers is read from them, not from the in-memory uncollected tracking: a finished
 * offer is collectable and the units sitting in a cancelled sell are not sellable.
 */
public class StatelessEngineInputsTest {

    private static final long NOW = 1_000_000L;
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

    private static Offer buy(long price, int total, int traded, boolean active) {
        return new Offer(OfferStatus.BUY, WHIP, price, total, price * traded, traded, 0, active, false);
    }

    private static Offer sell(long price, int total, int traded, boolean active) {
        return new Offer(OfferStatus.SELL, WHIP, price, total, price * traded, traded, 0, active, false);
    }

    /** Nothing tracked as uncollected: the state right after a restart. */
    private static Account account(Market market, List<Holding> held, Map<Integer, Offer> bySlot) {
        StatusOfferList list = new StatusOfferList();
        bySlot.forEach(list::set);
        return EngineAdapterOverloads.buildAccount(market, 0, null, list, null, Collections.<Integer>emptySet(), held,
                Collections.<Integer, BuyLimitUsage>emptyMap(), 0, true, NOW);
    }

    private static Settings settings() {
        return EngineAdapterOverloads.buildSettings(5, RiskLevel.MEDIUM, 0L, false, true, Collections.<Integer>emptyList());
    }

    @Test
    public void aFinishedBuyWithNoTrackingIsCollectedForSellNotSold() {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Account a = account(market, Collections.singletonList(new Holding(WHIP, 128, 900)),
                Collections.singletonMap(0, buy(900, 128, 128, false)));
        assertTrue(a.slots.get(0).hasUncollected);
        com.flipassistant.engine.Suggestion s = EngineOverloads.suggest(market, a, settings());
        assertEquals(com.flipassistant.engine.SuggestionType.COLLECT, s.type);
        assertEquals(ReasonCode.COLLECT_FOR_SELL, s.reason);
    }

    @Test
    public void everyFinishedStateIsCollectableWithNoTracking() {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        // BOUGHT, SOLD, CANCELLED_BUY (partly filled) and CANCELLED_SELL are all not-active offers
        for (Offer finished : new Offer[]{buy(900, 10, 10, false), sell(1000, 10, 10, false),
                buy(900, 10, 4, false), sell(1000, 10, 4, false)}) {
            Account a = account(market, Collections.<Holding>emptyList(), Collections.singletonMap(0, finished));
            assertTrue(a.slots.get(0).finished);
            assertTrue(a.slots.get(0).hasUncollected);
        }
    }

    @Test
    public void anActiveOfferWithNoTrackingHasNothingToCollect() {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Account a = account(market, Collections.<Holding>emptyList(), Collections.singletonMap(0, buy(900, 128, 50, true)));
        assertFalse(a.slots.get(0).hasUncollected);
    }

    @Test
    public void aCancelledBuyThatFilledNothingIsCollectedButNotForSelling() {
        // it holds only the gp refund: with the item in the bag too, the item is sold, not "collected for sell"
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(0, buy(900, 50, 0, false));
        Account a = account(market, Collections.singletonList(new Holding(WHIP, 20, 900)), bySlot);
        assertTrue(a.slots.get(0).hasUncollected);
        com.flipassistant.engine.Suggestion s = EngineOverloads.suggest(market, a, settings());
        assertFalse(s.reason == ReasonCode.COLLECT_FOR_SELL);
    }

    @Test
    public void aCancelledSellRemainderIsNotSellable() {
        // 100 on sale, 20 sold (holdings already 80 after the sell credit), then cancelled: the 80 sit in the slot
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Account a = account(market, Collections.singletonList(new Holding(WHIP, 80, 900)),
                Collections.singletonMap(0, sell(1000, 100, 20, false)));
        assertTrue(a.held.isEmpty());
    }

    @Test
    public void aCancelledSellRemainderIsNotCountedTwiceNextToAnActiveSell() {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Map<Integer, Offer> bySlot = new HashMap<>();
        bySlot.put(0, sell(1000, 50, 20, true));   // 30 still on sale
        bySlot.put(1, sell(1000, 50, 10, false));  // cancelled: 40 unsold in the slot
        Account a = account(market, Collections.singletonList(new Holding(WHIP, 100, 900)), bySlot);
        assertEquals(1, a.held.size());
        assertEquals(30, a.held.get(0).quantity);
    }

    @Test
    public void aFinishedSellLeavesTheHoldingsAlone() {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        Account a = account(market, Collections.singletonList(new Holding(WHIP, 15, 900)),
                Collections.singletonMap(0, sell(1000, 20, 20, false)));
        assertEquals(15, a.held.get(0).quantity);
    }
}
