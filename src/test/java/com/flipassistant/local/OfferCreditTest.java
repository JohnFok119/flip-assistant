package com.flipassistant.local;

import com.flipassistant.engine.Holding;
import com.flipassistant.model.SavedOffer;
import com.google.gson.Gson;
import net.runelite.api.GrandExchangeOfferState;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OfferCreditTest {

    private static final long ACC = 7L;
    private static final int YEW = 1515;
    private static final long NOW = 2_000_000L;

    private LocalTradeTracker tracker;

    @Before
    public void setUp() {
        tracker = new LocalTradeTracker(new Gson());
    }

    private static SavedOffer offer(GrandExchangeOfferState state, int item, int sold, int total, long price, long spent) {
        SavedOffer o = new SavedOffer();
        o.setState(state);
        o.setItemId(item);
        o.setQuantitySold(sold);
        o.setTotalQuantity(total);
        o.setPrice(price);
        o.setSpent(spent);
        return o;
    }

    private SavedOffer buy(SavedOffer prev, boolean newOffer, int sold, int total, long price, long spent) {
        GrandExchangeOfferState s = sold >= total ? GrandExchangeOfferState.BOUGHT : GrandExchangeOfferState.BUYING;
        SavedOffer o = offer(s, YEW, sold, total, price, spent);
        OfferCredit.apply(tracker, ACC, o, prev, newOffer, NOW);
        return o;
    }

    @Test
    public void onlyOffersFromASuggestionCountTowardsSuggestedHoldings() {
        SavedOffer manual = offer(GrandExchangeOfferState.BOUGHT, YEW, 10, 10, 100, 1000);
        OfferCredit.apply(tracker, ACC, manual, null, true, NOW);
        assertTrue(tracker.suggestedHoldings(ACC).isEmpty());

        SavedOffer suggested = offer(GrandExchangeOfferState.BOUGHT, YEW, 5, 5, 100, 500);
        suggested.setWasFlipAssistantSuggestion(true);
        OfferCredit.apply(tracker, ACC, suggested, null, true, NOW);
        assertEquals(5, tracker.suggestedHoldings(ACC).get(0).quantity);
        assertEquals(15, tracker.holdings(ACC).get(0).quantity);
    }

    @Test
    public void firstSeenOfferWithFillsAlreadyDoneIsCreditedInFull() {
        // 554 filled before the plugin saw the offer at all, then it fills on to 3520
        SavedOffer first = buy(null, true, 554, 3520, 190, 554 * 189L);
        assertEquals(554, first.getCreditedQty());
        assertEquals(554, tracker.holdings(ACC).get(0).quantity);

        SavedOffer last = buy(first, false, 3520, 3520, 190, 3520 * 189L);
        List<Holding> held = tracker.holdings(ACC);
        assertEquals(1, held.size());
        assertEquals(3520, held.get(0).quantity);
        assertEquals(189, held.get(0).buyPrice);
        assertEquals(3520, last.getCreditedQty());
        assertEquals(3520 * 189L, last.getCreditedGp());
    }

    @Test
    public void fillsMadeOfflineAreCreditedOnTheNextEvent() {
        SavedOffer before = buy(null, true, 200, 3000, 100, 20_000);
        // the player logs off; on login the offer shows 1000 more filled
        SavedOffer after = buy(before, false, 1200, 3000, 100, 119_000);
        assertEquals(1200, tracker.holdings(ACC).get(0).quantity);
        // exact gp from the GE, averaged: 119000 / 1200 = 99 (integer)
        assertEquals(99, tracker.holdings(ACC).get(0).buyPrice);
        assertEquals(1200, after.getCreditedQty());
    }

    @Test
    public void repeatedIdenticalEventsDoNotDoubleCount() {
        SavedOffer a = buy(null, true, 300, 1000, 50, 14_000);
        SavedOffer b = buy(a, false, 300, 1000, 50, 14_000);
        SavedOffer c = buy(b, false, 300, 1000, 50, 14_000);
        assertEquals(300, tracker.holdings(ACC).get(0).quantity);
        assertEquals(300, c.getCreditedQty());
        assertEquals(14_000, c.getCreditedGp());
        // a cancelled buy keeps its fills and adds nothing
        SavedOffer cancelled = offer(GrandExchangeOfferState.CANCELLED_BUY, YEW, 300, 1000, 50, 14_000);
        OfferCredit.apply(tracker, ACC, cancelled, c, false, NOW);
        assertEquals(300, tracker.holdings(ACC).get(0).quantity);
    }

    @Test
    public void emptySlotResetsAndTheNextOfferStartsFromZero() {
        SavedOffer done = buy(null, true, 1000, 1000, 50, 49_000);
        assertEquals(1000, done.getCreditedQty());

        SavedOffer empty = offer(GrandExchangeOfferState.EMPTY, 0, 0, 0, 0, 0);
        empty.setCreditedQty(999); // stale values must not survive
        OfferCredit.apply(tracker, ACC, empty, done, true, NOW);
        assertEquals(0, empty.getCreditedQty());
        assertEquals(0, empty.getCreditedGp());

        SavedOffer next = buy(empty, true, 100, 500, 60, 5_900);
        assertEquals(100, next.getCreditedQty());
        assertEquals(1100, tracker.holdings(ACC).get(0).quantity);
    }

    @Test
    public void aDifferentOfferInTheSlotIgnoresThePreviousCredit() {
        SavedOffer old = buy(null, true, 1000, 1000, 50, 49_000);
        // replaced without an empty event in between: treated as new, credited from 0
        SavedOffer replacement = buy(old, true, 10, 400, 70, 690);
        assertEquals(10, replacement.getCreditedQty());
        assertEquals(1010, tracker.holdings(ACC).get(0).quantity);
    }

    @Test
    public void legacySavedOfferCreditsOnlyTheFillsAfterItsSavedState() {
        // saved before credit tracking: credited fields missing (creditTracked false), 3000 filled
        SavedOffer legacy = offer(GrandExchangeOfferState.BUYING, YEW, 3000, 4000, 190, 3000 * 189L);
        assertFalse(legacy.isCreditTracked());
        // and an old JSON file without the fields loads the same way
        SavedOffer fromOldJson = new Gson().fromJson(
                "{\"itemId\":1515,\"quantitySold\":3000,\"totalQuantity\":4000,\"price\":190,\"spent\":567000,\"state\":\"BUYING\"}",
                SavedOffer.class);
        assertFalse(fromOldJson.isCreditTracked());
        assertEquals(0, fromOldJson.getCreditedQty());
        tracker.recordBuy(ACC, YEW, 3000, 3000 * 189L, NOW); // what the old logic had already booked

        SavedOffer next = buy(legacy, false, 3520, 4000, 190, 3520 * 189L);
        assertEquals(3520, tracker.holdings(ACC).get(0).quantity); // 520 added, not 3520
        assertEquals(189, tracker.holdings(ACC).get(0).buyPrice);
        assertTrue(next.isCreditTracked());
        assertEquals(3520, next.getCreditedQty());
    }

    @Test
    public void noSavedStateCreditsTheFullFilledAmount() {
        buy(null, true, 3520, 4000, 190, 3520 * 189L);
        assertEquals(3520, tracker.holdings(ACC).get(0).quantity);
    }

    @Test
    public void sellOfferDebitsHoldings() {
        tracker.recordBuy(ACC, YEW, 3520, 3520 * 189L, NOW);
        SavedOffer s1 = offer(GrandExchangeOfferState.SELLING, YEW, 500, 3520, 200, 100_000);
        OfferCredit.apply(tracker, ACC, s1, null, true, NOW);
        assertEquals(3020, tracker.holdings(ACC).get(0).quantity);
        assertEquals(189, tracker.holdings(ACC).get(0).buyPrice);

        // same event again: no further debit
        SavedOffer s2 = offer(GrandExchangeOfferState.SELLING, YEW, 500, 3520, 200, 100_000);
        OfferCredit.apply(tracker, ACC, s2, s1, false, NOW);
        assertEquals(3020, tracker.holdings(ACC).get(0).quantity);

        SavedOffer s3 = offer(GrandExchangeOfferState.SOLD, YEW, 3520, 3520, 200, 704_000);
        OfferCredit.apply(tracker, ACC, s3, s2, false, NOW);
        assertTrue(tracker.holdings(ACC).isEmpty());
    }
}
