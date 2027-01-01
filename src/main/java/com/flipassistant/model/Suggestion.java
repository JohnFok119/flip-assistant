package com.flipassistant.model;

import com.flipassistant.engine.Horizon;
import com.flipassistant.ui.graph.model.Data;
import com.google.gson.annotations.SerializedName;
import lombok.*;
import lombok.extern.slf4j.Slf4j;

import java.text.NumberFormat;
import java.time.Instant;
import java.util.*;

@Setter
@Getter
@AllArgsConstructor
@ToString
@NoArgsConstructor
@Slf4j
public class Suggestion {
    private SuggestionType type;
    private int boxId;
    private int itemId;
    private long price;
    private int quantity;
    private String name;
    private int id;
    private String message = "";
    private Double expectedProfit;
    /** Runtime only: the profit of a buy when all of it fills and sells. Null for the other types. */
    private Double fullProfit;
    private Double expectedDuration;
    @SerializedName("is_hold")
    private boolean isHold;
    private Map<Integer, Integer> bankItems;
    private Data graphData;
    private Instant timeIssued;
    /** The engine's horizon for this suggestion (QUICK or SWING for now); null when it has none. */
    private Horizon horizon;
    /** The engine's confidence, 0 to 1; null when it has none. */
    private Double confidence;
    /** The price the flip is expected to sell at, in gp; 0 when unknown. Drawn on the side panel graph. */
    private long targetSellPrice;
    /** Runtime only (not in any proto): the local engine suggested COLLECT, carried as a WAIT. */
    private boolean collectNeeded;
    /**
     * Runtime only: a BUY that needs this many gp withdrawn from the bank first (the player carries less than the
     * buy costs). 0 = none. Such a BUY is not a "collect needed" case.
     */
    private long withdrawGp;

    public volatile int actionedTick = -1;


    public boolean equals(Suggestion other) {
        return this.type == other.type
                && this.itemId == other.itemId
                && this.name.equals(other.name);
    }

    public boolean isWaitSuggestion() {
        return type == SuggestionType.WAIT;
    }

    /** The message of the WAIT shown until the Wiki prices (/mapping, /latest, /1h) have loaded. */
    public static final String LOADING_PRICES_MESSAGE = "Loading prices…";

    /** True for the "Loading prices" WAIT: a placeholder, not a decision of the engine. */
    public boolean isLoadingPrices() {
        return type == SuggestionType.WAIT && LOADING_PRICES_MESSAGE.equals(message);
    }

    public boolean isAbortSuggestion() {
        return type == SuggestionType.ABORT;
    }

    public boolean isBuySuggestion() {
        return type == SuggestionType.BUY || type == SuggestionType.MODIFY_BUY;
    }

    public boolean isSellSuggestion() {
        return type == SuggestionType.SELL || type == SuggestionType.MODIFY_SELL;
    }

    public boolean isModifySuggestion() {
        return type == SuggestionType.MODIFY_BUY || type == SuggestionType.MODIFY_SELL;
    }

    public String offerType() {
        if (isBuySuggestion()) {
            return "buy";
        }
        if (isSellSuggestion()) {
            return "sell";
        }
        return null;
    }

    public String toMessage() {
        NumberFormat formatter = NumberFormat.getNumberInstance();
        String string = "Flip Assistant: ";
        if (type == null) {
            return string + "Unknown suggestion type";
        }
        switch (type) {
            case BUY:
                string += String.format("%s %s %s for %s gp",
                        isHold ? "Buy and hold" : "Buy",
                        formatter.format(quantity), name, formatter.format(price));
                break;
            case MODIFY_BUY:
                string += String.format("Modify buy offer for %s %s to %s gp",
                        formatter.format(quantity), name, formatter.format(price));
                break;
            case SELL:
                string += String.format("Sell %s %s for %s gp",
                        formatter.format(quantity), name, formatter.format(price));
                break;
            case MODIFY_SELL:
                string += String.format("Modify sell offer for %s %s to %s gp",
                        formatter.format(quantity), name, formatter.format(price));
                break;
            case ABORT:
                string += "Abort " + name;
                break;
            case WAIT:
                string += "Wait";
                break;
            default:
                string += "Unknown suggestion type";
                break;
        }
        return string;
    }
}
