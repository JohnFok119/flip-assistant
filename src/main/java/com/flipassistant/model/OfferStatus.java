package com.flipassistant.model;

import com.google.gson.annotations.SerializedName;
import net.runelite.api.GrandExchangeOfferState;

public enum OfferStatus {
    @SerializedName("buy")
    BUY,
    @SerializedName("sell")
    SELL,
    @SerializedName("empty")
    EMPTY,
    /**
     * Only in the stored transactions: the player keeps the unsold units of the item (the Keep item button), except
     * the transaction's quantity, which was already up for sale.
     */
    @SerializedName("keep")
    KEEP;

    static OfferStatus fromRunelite(GrandExchangeOfferState state) {
        OfferStatus status;
        switch (state) {
            case SELLING:
            case CANCELLED_SELL:
            case SOLD:
                status = SELL;
                break;
            case BUYING:
            case CANCELLED_BUY:
            case BOUGHT:
                status = BUY;
                break;
            default:
                status = EMPTY;
        }
        return status;
    }
}
