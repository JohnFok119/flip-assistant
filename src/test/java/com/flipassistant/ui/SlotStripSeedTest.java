package com.flipassistant.ui;

import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** The GE slot strip starts from the offers already told, so it is not blank after a start or a re-enable. */
public class SlotStripSeedTest {

    private static Offer buy(int item, int total, int traded) {
        return new Offer(OfferStatus.BUY, item, 900, total, 900L * traded, traded, 0, true, false);
    }

    @Test
    public void seededOffersAppearInTheirSlotsAndMissingOnesAreSkipped() {
        GeSlotStrip strip = new GeSlotStrip(id -> null);
        Offer[] offers = new Offer[8];
        String[] names = new String[8];
        offers[2] = buy(4151, 100, 40);
        names[2] = "Abyssal whip";

        FlipsTab.seedSlotStrip(strip, offers, names);

        strip.pin(2);
        assertEquals(4151, strip.getPinnedOffer().getItemId());
        assertEquals("Abyssal whip", strip.getPinnedName());
        strip.followSuggestion();
        strip.pin(5); // never told: still empty, cannot be pinned
        assertNull(strip.getPinnedOffer());
    }

    @Test
    public void aNullNameListIsFine() {
        GeSlotStrip strip = new GeSlotStrip(id -> null);
        Offer[] offers = new Offer[8];
        offers[0] = buy(4151, 100, 40);

        FlipsTab.seedSlotStrip(strip, offers, null);

        strip.pin(0);
        assertEquals(4151, strip.getPinnedOffer().getItemId());
        assertNull(strip.getPinnedName());
    }
}
