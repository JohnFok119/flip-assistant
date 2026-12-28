package com.flipassistant.local;

import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.EngineDefaults;
import com.flipassistant.engine.Holding;
import com.google.gson.Gson;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LocalTradeTrackerTest {

    private static final long ACC = 42L;
    private static final long T0 = 1_000_000L;
    private static final long WINDOW = EngineDefaults.BUY_LIMIT_WINDOW_SECONDS;

    private final Gson gson = new Gson();
    private LocalTradeTracker tracker;

    @Before
    public void setUp() {
        tracker = new LocalTradeTracker(gson);
    }

    // ---- buy-limit window

    @Test
    public void windowStartsAtFirstBuyAndAccumulates() {
        tracker.recordBuy(ACC, 4151, 50, 5_000, T0);
        tracker.recordBuy(ACC, 4151, 30, 3_000, T0 + 3_600);

        BuyLimitUsage usage = tracker.buyLimitUsage(ACC).get(4151);
        assertNotNull(usage);
        assertEquals(80, usage.unitsBought);
        assertEquals(T0, usage.windowStartSec);
        // the engine reads it: limit 100 -> 20 left inside the window
        assertEquals(Long.valueOf(20), BuyLimitUsage.limitLeft(100L, usage, T0 + 3_600));
    }

    @Test
    public void windowExpiresAfterFourHoursAndRestartsAtNextBuy() {
        tracker.recordBuy(ACC, 4151, 50, 5_000, T0);
        // one second before expiry: still the same window
        tracker.recordBuy(ACC, 4151, 10, 1_000, T0 + WINDOW - 1);
        assertEquals(60, tracker.buyLimitUsage(ACC).get(4151).unitsBought);
        assertEquals(T0, tracker.buyLimitUsage(ACC).get(4151).windowStartSec);

        // the first buy after the window ran out starts a new one
        tracker.recordBuy(ACC, 4151, 7, 700, T0 + WINDOW + 500);
        BuyLimitUsage usage = tracker.buyLimitUsage(ACC).get(4151);
        assertEquals(7, usage.unitsBought);
        assertEquals(T0 + WINDOW + 500, usage.windowStartSec);
    }

    @Test
    public void windowExactlyFourHoursOldIsExpired() {
        tracker.recordBuy(ACC, 4151, 50, 5_000, T0);
        tracker.recordBuy(ACC, 4151, 5, 500, T0 + WINDOW);
        BuyLimitUsage usage = tracker.buyLimitUsage(ACC).get(4151);
        assertEquals(5, usage.unitsBought);
        assertEquals(T0 + WINDOW, usage.windowStartSec);
    }

    @Test
    public void sellsDoNotTouchTheBuyLimitWindow() {
        tracker.recordBuy(ACC, 4151, 50, 5_000, T0);
        tracker.recordSell(ACC, 4151, 50);
        BuyLimitUsage usage = tracker.buyLimitUsage(ACC).get(4151);
        assertEquals(50, usage.unitsBought);
    }

    @Test
    public void itemsAndAccountsAreTrackedSeparately() {
        tracker.recordBuy(ACC, 1, 10, 100, T0);
        tracker.recordBuy(ACC, 2, 20, 400, T0 + 5);
        tracker.recordBuy(99L, 1, 3, 30, T0 + 9);
        assertEquals(10, tracker.buyLimitUsage(ACC).get(1).unitsBought);
        assertEquals(20, tracker.buyLimitUsage(ACC).get(2).unitsBought);
        assertEquals(3, tracker.buyLimitUsage(99L).get(1).unitsBought);
        assertNull(tracker.buyLimitUsage(99L).get(2));
    }

    // ---- holdings

    @Test
    public void holdingsKeepAverageBuyPrice() {
        tracker.recordBuy(ACC, 4151, 10, 1_000, T0);   // 100 each
        tracker.recordBuy(ACC, 4151, 10, 2_000, T0 + 60); // 200 each

        List<Holding> held = tracker.holdings(ACC);
        assertEquals(1, held.size());
        assertEquals(4151, held.get(0).itemId);
        assertEquals(20, held.get(0).quantity);
        assertEquals(150, held.get(0).buyPrice);
    }

    @Test
    public void sellingSubtractsQuantityAndKeepsAverage() {
        tracker.recordBuy(ACC, 4151, 10, 1_000, T0);
        tracker.recordBuy(ACC, 4151, 10, 2_000, T0 + 60);
        tracker.recordSell(ACC, 4151, 5);

        Holding h = tracker.holdings(ACC).get(0);
        assertEquals(15, h.quantity);
        assertEquals(150, h.buyPrice);

        tracker.recordSell(ACC, 4151, 15);
        assertTrue(tracker.holdings(ACC).isEmpty());
    }

    @Test
    public void sellingMoreThanHeldClearsAndNeverGoesNegative() {
        tracker.recordBuy(ACC, 4151, 10, 1_000, T0);
        tracker.recordSell(ACC, 4151, 25);
        assertTrue(tracker.holdings(ACC).isEmpty());
    }

    @Test
    public void keptItemIsForgottenButNewBuysAreTracked() {
        tracker.recordBuy(ACC, 4151, 10, 1_000, T0, true);
        tracker.recordBuy(ACC, 555, 7, 70, T0);
        tracker.keepItem(ACC, 4151, 0);

        assertEquals(1, tracker.holdings(ACC).size());
        assertEquals(555, tracker.holdings(ACC).get(0).itemId);
        assertTrue(tracker.suggestedHoldings(ACC).isEmpty());
        assertEquals(10, tracker.buyLimitUsage(ACC).get(4151).unitsBought);

        tracker.recordBuy(ACC, 4151, 3, 600, T0 + 60);
        Holding again = tracker.holdings(ACC).get(1); // sorted by item id
        assertEquals(3, again.quantity);
        assertEquals(200, again.buyPrice);
    }

    @Test
    public void keepingLeavesTheUnitsAlreadyForSale() {
        tracker.recordBuy(ACC, 4151, 100, 80_000, T0, true);
        tracker.keepItem(ACC, 4151, 60);
        assertEquals(60, tracker.holdings(ACC).get(0).quantity);
        assertEquals(800, tracker.holdings(ACC).get(0).buyPrice);
        assertEquals(60, tracker.suggestedHoldings(ACC).get(0).quantity);
        tracker.keepItem(ACC, 4151, 60); // nothing left to keep
        assertEquals(60, tracker.holdings(ACC).get(0).quantity);
        tracker.keepItem(ACC, 999, 0);
        tracker.keepItem(-1, 4151, 0);
    }

    @Test
    public void itemsNeverBoughtThroughTheGeAreNeverHoldings() {
        tracker.recordSell(ACC, 555, 100);
        assertTrue(tracker.holdings(ACC).isEmpty());
        assertTrue(tracker.buyLimitUsage(ACC).isEmpty());
    }

    // ---- file content

    @Test
    public void jsonRoundTrips() {
        tracker.recordBuy(ACC, 4151, 10, 1_000, T0);
        tracker.recordBuy(ACC, 2, 3, 30, T0 + 1);
        String json = tracker.toJson(ACC);

        LocalTradeTracker.AccountTrades back = gson.fromJson(json, LocalTradeTracker.AccountTrades.class);
        assertEquals(2, back.items.size());
        assertEquals(10, back.items.get(4151).heldQuantity);
        assertEquals(1_000, back.items.get(4151).heldSpent);
        assertEquals(T0, back.items.get(4151).windowStartSec);
        Map<Integer, LocalTradeTracker.ItemTrades> items = back.items;
        assertEquals(3, items.get(2).unitsBoughtInWindow);
    }

    @Test
    public void sellOfAMixedHoldingReducesSuggestedQtyFirstAndNeverBelowZero() {
        tracker.recordBuy(ACC, 1515, 60, 60L * 100, T0, true);
        tracker.recordBuy(ACC, 1515, 40, 40L * 100, T0, false);
        LocalTradeTracker.ItemTrades t = gson.fromJson(tracker.toJson(ACC), LocalTradeTracker.AccountTrades.class).items.get(1515);
        assertEquals(100, t.heldQuantity);
        assertEquals(60, t.suggestedQty);

        tracker.recordSell(ACC, 1515, 25);
        t = gson.fromJson(tracker.toJson(ACC), LocalTradeTracker.AccountTrades.class).items.get(1515);
        assertEquals(75, t.heldQuantity);
        assertEquals(35, t.suggestedQty);

        tracker.recordSell(ACC, 1515, 50);
        t = gson.fromJson(tracker.toJson(ACC), LocalTradeTracker.AccountTrades.class).items.get(1515);
        assertEquals(25, t.heldQuantity);
        assertEquals(0, t.suggestedQty);
        assertTrue(tracker.suggestedHoldings(ACC).isEmpty());
    }

    @Test
    public void oldJsonWithoutSuggestedQtyLoadsAsZero() {
        LocalTradeTracker.AccountTrades back = gson.fromJson(
                "{\"items\":{\"1515\":{\"windowStartSec\":1,\"unitsBoughtInWindow\":5,\"heldQuantity\":5,\"heldSpent\":500}}}",
                LocalTradeTracker.AccountTrades.class);
        assertEquals(0, back.items.get(1515).suggestedQty);
        assertEquals(5, back.items.get(1515).heldQuantity);
    }

    @Test
    public void lastBuyFillSecIsSetByEveryBuyAndPersistedInTheJson() {
        tracker.recordBuy(ACC, 4151, 10, 1_000, T0);
        assertEquals(T0, tracker.holdings(ACC).get(0).lastBuyFillSec);
        tracker.recordBuy(ACC, 4151, 5, 500, T0 + 600);
        assertEquals(T0 + 600, tracker.holdings(ACC).get(0).lastBuyFillSec);

        LocalTradeTracker.AccountTrades back = gson.fromJson(tracker.toJson(ACC), LocalTradeTracker.AccountTrades.class);
        assertEquals(T0 + 600, back.items.get(4151).lastBuyFillSec);
    }

    @Test
    public void suggestedHoldingsCarryTheLastBuyFill() {
        tracker.recordBuy(ACC, 1515, 10, 1_000, T0, true);
        assertEquals(T0, tracker.suggestedHoldings(ACC).get(0).lastBuyFillSec);
    }

    @Test
    public void oldJsonWithoutLastBuyFillSecLoadsAsZero() {
        LocalTradeTracker.AccountTrades back = gson.fromJson(
                "{\"items\":{\"1515\":{\"windowStartSec\":1,\"unitsBoughtInWindow\":5,\"heldQuantity\":5,\"heldSpent\":500}}}",
                LocalTradeTracker.AccountTrades.class);
        assertEquals(0, back.items.get(1515).lastBuyFillSec);
    }

    @Test
    public void averageBuyPriceSurvivesAFullSell() {
        tracker.recordBuy(ACC, 4151, 10, 1_000, T0);
        assertEquals(Long.valueOf(100), tracker.averageBuyPrices(ACC).get(4151));
        tracker.recordSell(ACC, 4151, 4);
        assertEquals(Long.valueOf(100), tracker.averageBuyPrices(ACC).get(4151));
        tracker.recordSell(ACC, 4151, 6);
        // nothing held any more, but the price the sells were made against is kept
        assertTrue(tracker.holdings(ACC).isEmpty());
        assertEquals(Long.valueOf(100), tracker.averageBuyPrices(ACC).get(4151));
        assertNull(tracker.averageBuyPrices(ACC).get(999));
        assertEquals(Long.valueOf(100), tracker.averageBuyPrice(ACC, 4151));
        assertNull(tracker.averageBuyPrice(ACC, 999));
    }

    @Test
    public void recordConsumedLowersHoldingsLikeASaleButLeavesTheBuyLimitAndAnyFlipAlone() {
        tracker.recordBuy(ACC, 1215, 10, 5_000, T0, true);
        String jsonBefore = tracker.toJson(ACC);

        tracker.recordConsumed(ACC, 1215, 1);

        // one unit gone, the average price of the rest unchanged, the suggested units follow
        List<com.flipassistant.engine.Holding> held = tracker.holdings(ACC);
        assertEquals(1, held.size());
        assertEquals(9, held.get(0).quantity);
        assertEquals(500, held.get(0).buyPrice);
        assertEquals(9, tracker.suggestedHoldings(ACC).get(0).quantity);
        // the buy-limit window is not touched (alching is not a sale and not a buy)
        BuyLimitUsage usage = tracker.buyLimitUsage(ACC).get(1215);
        assertEquals(10, usage.unitsBought);
        assertEquals(T0, usage.windowStartSec);
        // the tracker has no record of proceeds or flips at all: the state is the same fields, only the holding fell
        assertTrue(jsonBefore.contains("\"heldQuantity\":10"));
        assertTrue(tracker.toJson(ACC).contains("\"heldQuantity\":9"));

        // consuming more than is held empties the holding; consuming an unknown item does nothing
        tracker.recordConsumed(ACC, 1215, 50);
        assertTrue(tracker.holdings(ACC).isEmpty());
        tracker.recordConsumed(ACC, 999, 1);
        assertNull(tracker.buyLimitUsage(ACC).get(999));
    }

    @Test
    public void fileNameIsPerAccount() {
        assertEquals("acc_42_local_trades.json", String.format(LocalTradeTracker.FILE_TEMPLATE, ACC));
    }
}
