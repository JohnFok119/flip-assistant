package com.flipassistant.local;

import com.flipassistant.engine.Holding;
import com.google.gson.Gson;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class FlipBadgesTest {

    private static final long ACC = 11L;

    @Test
    public void everyItemWithAHoldingAboveZeroGetsABadge() {
        List<Holding> holdings = Arrays.asList(new Holding(1515, 3520, 189), new Holding(4151, 2, 1_500_000));
        assertEquals(new HashSet<>(Arrays.asList(1515, 4151)), FlipBadges.badgedItemIds(holdings));
    }

    @Test
    public void zeroHoldingsAndMissingListsGiveNoBadges() {
        assertTrue(FlipBadges.badgedItemIds(Collections.singletonList(new Holding(1, 0, 10))).isEmpty());
        assertTrue(FlipBadges.badgedItemIds(Collections.emptyList()).isEmpty());
        assertTrue(FlipBadges.badgedItemIds(null).isEmpty());
    }

    @Test
    public void badgesFollowTheTrackerWhenAnItemIsBoughtAndSoldOut() {
        LocalTradeTracker tracker = new LocalTradeTracker(new Gson());
        tracker.recordBuy(ACC, 1515, 3520, 3520L * 189, 1_000L, true);
        Set<Integer> ids = FlipBadges.badgedItemIds(tracker.suggestedHoldings(ACC));
        assertTrue(ids.contains(1515));

        tracker.recordSell(ACC, 1515, 3520);
        assertTrue(FlipBadges.badgedItemIds(tracker.suggestedHoldings(ACC)).isEmpty());
        // another account has none of it
        assertTrue(FlipBadges.badgedItemIds(tracker.suggestedHoldings(99L)).isEmpty());
    }

    @Test
    public void suggestedBuyGivesABadgeAndTooltip() {
        LocalTradeTracker tracker = new LocalTradeTracker(new Gson());
        tracker.recordBuy(ACC, 1515, 100, 100L * 189, 1_000L, true);
        assertEquals(Collections.singleton(1515), FlipBadges.badgedItemIds(tracker.suggestedHoldings(ACC), true));
        assertEquals("Flip: 100 bought at 189 gp avg",
                FlipBadges.tooltipLine(FlipBadges.byItemId(tracker.suggestedHoldings(ACC), true).get(1515)));
    }

    @Test
    public void manualBuyGivesNoBadgeEvenThoughTheHoldingIsAboveZero() {
        LocalTradeTracker tracker = new LocalTradeTracker(new Gson());
        tracker.recordBuy(ACC, 1515, 100, 100L * 189, 1_000L, false);
        assertEquals(1, tracker.holdings(ACC).size());
        assertTrue(FlipBadges.badgedItemIds(tracker.suggestedHoldings(ACC), true).isEmpty());
        assertTrue(FlipBadges.byItemId(tracker.suggestedHoldings(ACC), true).isEmpty());
    }

    @Test
    public void togglesOffGiveNoBadgeOrTooltip() {
        LocalTradeTracker tracker = new LocalTradeTracker(new Gson());
        tracker.recordBuy(ACC, 1515, 100, 100L * 189, 1_000L, true);
        assertTrue(FlipBadges.badgedItemIds(tracker.suggestedHoldings(ACC), false).isEmpty());
        assertTrue(FlipBadges.byItemId(tracker.suggestedHoldings(ACC), false).isEmpty());
    }

    @Test
    public void tooltipLineShowsQuantityAndAveragePrice() {
        assertEquals("Flip: 3,520 bought at 189 gp avg", FlipBadges.tooltipLine(new Holding(1515, 3520, 189)));
        assertEquals("Flip: 2 bought at 1,500,000 gp avg", FlipBadges.tooltipLine(new Holding(4151, 2, 1_500_000)));
    }

    @Test
    public void byItemIdKeepsOnlyPositiveHoldings() {
        List<Holding> holdings = Arrays.asList(new Holding(1, 5, 10), new Holding(2, 0, 10));
        assertEquals(Collections.singleton(1), FlipBadges.byItemId(holdings).keySet());
    }
}
