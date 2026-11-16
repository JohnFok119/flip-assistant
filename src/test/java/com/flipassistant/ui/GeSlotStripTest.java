package com.flipassistant.ui;

import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GeSlotStripTest {

    private static Offer buy(int item, long price, int total, int traded, boolean active) {
        return new Offer(OfferStatus.BUY, item, price, total, price * traded, traded, 0, active, false);
    }

    private static Offer sell(int item, long price, int total, int traded, boolean active) {
        return new Offer(OfferStatus.SELL, item, price, total, price * traded, traded, 0, active, false);
    }

    private static GeSlotStrip strip() {
        return new GeSlotStrip(id -> null);
    }

    @Test
    public void emptyOfferIsEmpty() {
        assertEquals(GeSlotStrip.Kind.EMPTY, GeSlotStrip.kindOf(Offer.getEmptyOffer(2)));
        assertEquals(GeSlotStrip.Kind.EMPTY, GeSlotStrip.kindOf(null));
    }

    @Test
    public void partlyFilledBuyIsBuyingWithProgress() {
        Offer o = buy(960, 113, 1594, 598, true);
        assertEquals(GeSlotStrip.Kind.BUYING, GeSlotStrip.kindOf(o));
        assertEquals(598.0 / 1594.0, GeSlotStrip.progressOf(o), 1e-9);
    }

    @Test
    public void activeSellIsSelling() {
        assertEquals(GeSlotStrip.Kind.SELLING, GeSlotStrip.kindOf(sell(960, 120, 100, 10, true)));
    }

    @Test
    public void finishedOfferIsComplete() {
        assertEquals(GeSlotStrip.Kind.COMPLETE, GeSlotStrip.kindOf(buy(960, 113, 50, 50, false)));
        assertEquals(GeSlotStrip.Kind.COMPLETE, GeSlotStrip.kindOf(sell(960, 120, 50, 50, false)));
        // a cancelled, part-filled offer is not complete
        assertEquals(GeSlotStrip.Kind.BUYING, GeSlotStrip.kindOf(buy(960, 113, 50, 20, false)));
    }

    @Test
    public void tooltipText() {
        Offer o = buy(960, 113, 1594, 598, true);
        assertEquals("Slot 3: Buy 1,594 × Plank at 113 — 598/1,594 filled", GeSlotStrip.tooltipOf(2, o, "Plank"));
        assertEquals("Slot 1: empty", GeSlotStrip.tooltipOf(0, Offer.getEmptyOffer(0), null));
        assertEquals("Slot 2: Sell 10 × item 5 at 1,200 — 0/10 filled", GeSlotStrip.tooltipOf(1, sell(5, 1200, 10, 0, true), null));
    }

    @Test
    public void pinStaysAndSuggestionButtonUnpins() {
        GeSlotStrip s = strip();
        assertTrue(s.isFollowingSuggestion());
        s.onOffer(3, buy(960, 113, 100, 10, true), "Plank");
        s.pin(3);
        assertEquals(960, s.getPinnedOffer().getItemId());
        // the pin stays through a progress update
        s.onOffer(3, buy(960, 113, 100, 40, true), "Plank");
        assertEquals(40, s.getPinnedOffer().getAmountTraded());
        s.followSuggestion();
        assertTrue(s.isFollowingSuggestion());
        assertNull(s.getPinnedOffer());
    }

    @Test
    public void emptySlotCannotBePinnedAndAnotherTileMovesThePin() {
        GeSlotStrip s = strip();
        s.onOffer(0, buy(1, 10, 5, 0, true), "A");
        s.onOffer(1, sell(2, 20, 5, 0, true), "B");
        s.pin(5); // empty
        assertTrue(s.isFollowingSuggestion());
        s.pin(0);
        s.pin(1);
        assertEquals(2, s.getPinnedOffer().getItemId());
    }

    @Test
    public void pinnedSlotTurningEmptyGoesBackToSuggestion() {
        GeSlotStrip s = strip();
        int[] calls = {0};
        s.onOffer(2, buy(960, 113, 100, 100, false), "Plank");
        s.pin(2);
        s.setSelectionListener(() -> calls[0]++);
        s.onOffer(2, Offer.getEmptyOffer(2), null);
        assertTrue(s.isFollowingSuggestion());
        assertEquals(1, calls[0]);
        // a different slot emptying does not unpin
        s.onOffer(4, sell(7, 9, 3, 0, true), "X");
        s.pin(4);
        s.onOffer(1, Offer.getEmptyOffer(1), null);
        assertEquals(7, s.getPinnedOffer().getItemId());
    }
}
