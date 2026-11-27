package com.flipassistant.local;

import com.flipassistant.engine.EngineOverloads;
import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Holding;
import com.flipassistant.engine.Market;
import com.flipassistant.engine.ReasonCode;
import com.flipassistant.engine.Settings;
import com.flipassistant.engine.SuggestionEngine;
import com.flipassistant.model.GrandExchangeUncollectedManager;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.SavedOffer;
import com.flipassistant.model.StatusOfferList;
import com.flipassistant.prices.PriceStore;
import net.runelite.api.Client;
import net.runelite.api.GrandExchangeOfferState;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * After a client restart the in-memory uncollected is empty and the GE hands the plugin its offers again: a finished
 * offer is seeded from the offer itself, so the engine still asks for the collect and the gp still counts as cash.
 */
public class RestartSeedTest {

    private static final long ACC = 77L;
    private static final long NOW = 1_000_000L;
    private static final int WHIP = 4151;
    private static final int COINS = 995;

    private GrandExchangeUncollectedManager manager;

    @Before
    public void setUp() {
        manager = new GrandExchangeUncollectedManager(stubClient());
    }

    /** A Client whose every method returns the default (0 / false / null). */
    private static Client stubClient() {
        return (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class},
                (proxy, method, args) -> {
                    Class<?> r = method.getReturnType();
                    if (r == int.class) return 0;
                    if (r == long.class) return 0L;
                    if (r == boolean.class) return false;
                    return null;
                });
    }

    private static SavedOffer saved(GrandExchangeOfferState state, int total, int sold, long price, long spent) {
        SavedOffer o = new SavedOffer();
        o.setItemId(WHIP);
        o.setState(state);
        o.setTotalQuantity(total);
        o.setQuantitySold(sold);
        o.setPrice(price);
        o.setSpent(spent);
        return o;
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

    /** The account the way computeSuggestion builds it: uncollected and slot flags come from the manager. */
    private Account accountFromManager(Offer offerInSlot0, long inventoryGp, List<Holding> held) {
        Market market = EngineAdapter.buildMarket(storeWithWhip(), NOW);
        StatusOfferList offers = new StatusOfferList();
        offers.set(0, offerInSlot0);
        Set<Integer> flagged = new HashSet<>(manager.snapshotBySlot(ACC).keySet());
        return EngineAdapterOverloads.buildAccount(market, inventoryGp, manager.loadAllUncollected(ACC), offers, null, flagged,
                held, Collections.<Integer, BuyLimitUsage>emptyMap(), 0, true, NOW);
    }

    private static Settings settings() {
        return EngineAdapterOverloads.buildSettings(5, com.flipassistant.model.RiskLevel.MEDIUM, 0L, false, true,
                Collections.<Integer>emptyList());
    }

    private static Offer buyOffer(int total, int traded, boolean active) {
        return new Offer(OfferStatus.BUY, WHIP, 900, total, 900L * traded, traded, 0, active, false);
    }

    private static Offer sellOffer(int total, int traded, boolean active) {
        return new Offer(OfferStatus.SELL, WHIP, 1000, total, 1000L * traded, traded, 0, active, false);
    }

    // ---------------------------------------------------------------- the manager

    @Test
    public void firstEventPerSlotIsMarkedOnceUntilReset() {
        assertTrue(manager.markSeeded(ACC, 3));
        assertFalse(manager.markSeeded(ACC, 3));
        assertTrue(manager.markSeeded(ACC, 4));
        manager.reset(); // LOGIN_SCREEN
        assertTrue(manager.markSeeded(ACC, 3));
    }

    @Test
    public void aBoughtOfferSeedsItsFilledItems() {
        assertTrue(manager.seedFromOffer(ACC, 0, saved(GrandExchangeOfferState.BOUGHT, 128, 128, 900, 115_200)));
        assertEquals(Collections.singletonMap(WHIP, 128L), manager.snapshotBySlot(ACC).get(0));
    }

    @Test
    public void aCancelledBuySeedsItsFilledItemsAndTheRefundOfTheRest() {
        assertTrue(manager.seedFromOffer(ACC, 2, saved(GrandExchangeOfferState.CANCELLED_BUY, 100, 40, 900, 36_000)));
        Map<Integer, Long> slot = manager.snapshotBySlot(ACC).get(2);
        assertEquals(Long.valueOf(40), slot.get(WHIP));
        assertEquals(Long.valueOf(60L * 900), slot.get(COINS));
    }

    @Test
    public void aSoldOfferSeedsTheGpItReceivedAsReportedBySpent() {
        // spent is the coins traded as RuneLite reports them; no tax rule of our own is applied
        assertTrue(manager.seedFromOffer(ACC, 1, saved(GrandExchangeOfferState.SOLD, 20, 20, 1000, 19_800)));
        assertEquals(Collections.singletonMap(COINS, 19_800L), manager.snapshotBySlot(ACC).get(1));
    }

    @Test
    public void aCancelledSellSeedsTheUnsoldItemsAndTheGpOfTheSoldOnes() {
        assertTrue(manager.seedFromOffer(ACC, 5, saved(GrandExchangeOfferState.CANCELLED_SELL, 100, 30, 1000, 30_000)));
        Map<Integer, Long> slot = manager.snapshotBySlot(ACC).get(5);
        assertEquals(Long.valueOf(70), slot.get(WHIP));
        assertEquals(Long.valueOf(30_000), slot.get(COINS));
    }

    @Test
    public void seedingTheSameSlotTwiceReplacesInsteadOfAdding() {
        SavedOffer bought = saved(GrandExchangeOfferState.BOUGHT, 128, 128, 900, 115_200);
        manager.seedFromOffer(ACC, 0, bought);
        manager.seedFromOffer(ACC, 0, bought);
        assertEquals(Collections.singletonMap(WHIP, 128L), manager.snapshotBySlot(ACC).get(0));
    }

    @Test
    public void activeAndEmptyOffersAreNotSeeded() {
        assertFalse(manager.seedFromOffer(ACC, 0, saved(GrandExchangeOfferState.BUYING, 128, 50, 900, 45_000)));
        assertFalse(manager.seedFromOffer(ACC, 1, saved(GrandExchangeOfferState.SELLING, 128, 50, 900, 45_000)));
        SavedOffer empty = new SavedOffer();
        empty.setState(GrandExchangeOfferState.EMPTY);
        assertFalse(manager.seedFromOffer(ACC, 2, empty));
        assertTrue(manager.snapshotBySlot(ACC).isEmpty());
    }

    // ---------------------------------------------------------------- what the engine then does

    @Test
    public void restartWithAFinishedBuyStillSuggestsCollect() {
        manager.seedFromOffer(ACC, 0, saved(GrandExchangeOfferState.BOUGHT, 128, 128, 900, 115_200));
        Account a = accountFromManager(buyOffer(128, 128, false), 0, Collections.singletonList(new Holding(WHIP, 128, 900)));
        com.flipassistant.engine.Suggestion s = EngineOverloads.suggest(EngineAdapter.buildMarket(storeWithWhip(), NOW), a, settings());
        assertEquals(com.flipassistant.engine.SuggestionType.COLLECT, s.type);
        assertEquals(ReasonCode.COLLECT_FOR_SELL, s.reason);
    }

    @Test
    public void restartWithASoldSlotCountsItsGpAsCash() {
        manager.seedFromOffer(ACC, 0, saved(GrandExchangeOfferState.SOLD, 20, 20, 1000, 19_800));
        Account a = accountFromManager(sellOffer(20, 20, false), 5_000, Collections.<Holding>emptyList());
        assertEquals(5_000 + 19_800, a.cash);
        assertEquals(19_800, a.uncollectedCoins);
    }

    @Test
    public void anActivePartFilledBuyIsNotSeededAndIsNotCollected() {
        assertFalse(manager.seedFromOffer(ACC, 0, saved(GrandExchangeOfferState.BUYING, 128, 50, 900, 45_000)));
        Account a = accountFromManager(buyOffer(128, 50, true), 0, Collections.singletonList(new Holding(WHIP, 50, 900)));
        assertTrue(manager.snapshotBySlot(ACC).isEmpty());
        assertNotEquals(com.flipassistant.engine.SuggestionType.COLLECT,
                EngineOverloads.suggest(EngineAdapter.buildMarket(storeWithWhip(), NOW), a, settings()).type);
    }
}
