package com.flipassistant.local;

import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.SavedOffer;

/**
 * Credits the local holdings from the Grand Exchange's own numbers for a slot offer: on each event the
 * units filled so far minus the units already credited are booked, so a fill is counted exactly once
 * whether or not the plugin saw the steps in between (first sight of an offer in progress, offline fills).
 */
public final class OfferCredit {

    private OfferCredit() {
    }

    /**
     * @param updated  the offer as the GE reports it now; its credited fields are set here
     * @param prev     the saved state of the slot, or null
     * @param newOffer true when {@code updated} is a different offer from {@code prev} (or prev is null)
     */
    public static void apply(LocalTradeTracker tracker, long accountHash, SavedOffer updated, SavedOffer prev,
                             boolean newOffer, long nowSec) {
        OfferStatus status = updated.getOfferStatus();
        updated.setCreditTracked(true);
        if (status != OfferStatus.BUY && status != OfferStatus.SELL) {
            // an empty slot: nothing is credited and the next offer starts from 0
            updated.setCreditedQty(0);
            updated.setCreditedGp(0);
            return;
        }
        int baseQty = 0;
        long baseGp = 0;
        if (prev != null && !newOffer) {
            if (prev.isCreditTracked()) {
                baseQty = prev.getCreditedQty();
                baseGp = prev.getCreditedGp();
            } else {
                // saved before credit tracking: the old logic already booked what was filled in that state
                baseQty = prev.getQuantitySold();
                baseGp = prev.getSpent();
            }
        }
        int diffQty = updated.getQuantitySold() - baseQty;
        if (diffQty <= 0) {
            updated.setCreditedQty(baseQty);
            updated.setCreditedGp(baseGp);
            return;
        }
        long diffGp = updated.getSpent() - baseGp;
        if (status == OfferStatus.BUY) {
            tracker.recordBuy(accountHash, updated.getItemId(), diffQty, Math.max(0L, diffGp), nowSec,
                    updated.isWasFlipAssistantSuggestion(), updated.getTargetSellPrice());
        } else {
            tracker.recordSell(accountHash, updated.getItemId(), diffQty);
        }
        updated.setCreditedQty(updated.getQuantitySold());
        updated.setCreditedGp(updated.getSpent());
    }
}
