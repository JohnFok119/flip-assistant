package com.flipassistant.ui.livegraphs;

import com.flipassistant.model.FlipV2;
import com.flipassistant.model.OfferStatus;

import java.util.HashMap;
import java.util.Map;

/** Pure: the status chip and the one status line of a Cards tile. */
public final class TileText {

    private TileText() {
    }

    /**
     * The chip of an item. A GE offer wins, then the suggestion, then a pin, then a recent flip; null for none.
     *
     * @param offerSide the side of the player's offer for the item, or null / EMPTY for none
     */
    public static LiveGraphsTheme.Status status(OfferStatus offerSide, boolean suggestion, boolean pinned, boolean recent) {
        if (offerSide == OfferStatus.BUY) {
            return LiveGraphsTheme.Status.BUYING;
        }
        if (offerSide == OfferStatus.SELL) {
            return LiveGraphsTheme.Status.SELLING;
        }
        if (suggestion) {
            return LiveGraphsTheme.Status.SUGGESTED;
        }
        if (pinned) {
            return LiveGraphsTheme.Status.PINNED;
        }
        return recent ? LiveGraphsTheme.Status.FLIPPED : null;
    }

    /** "Buying 4,160 @ 144 · 25%": the offer's total quantity, its price and the filled share. */
    public static String offerLine(boolean buy, long total, long price, long traded) {
        return (buy ? "Buying " : "Selling ") + LiveFmt.gp(total) + " @ " + LiveFmt.gp(price)
                + " · " + LiveFmt.fillPct(traded, total) + "%";
    }

    /** "Buy 1,200 @ 9,180 · +45K": the suggestion; the profit part is left out when unknown. */
    public static String suggestionLine(boolean buy, long quantity, long price, Double expectedProfit) {
        String s = (buy ? "Buy " : "Sell ") + LiveFmt.gp(quantity) + " @ " + LiveFmt.gp(price);
        return expectedProfit == null ? s : s + " · " + signed(Math.round(expectedProfit));
    }

    /** "Last flip +97K". */
    public static String flipLine(long profit) {
        return "Last flip " + signed(profit);
    }

    /** Short gp with an explicit plus for zero and up. */
    public static String signed(long v) {
        return (v >= 0 ? "+" : "") + LiveFmt.gpShort(v);
    }

    /** The profit of the newest flip of each item (a flip's time is its close time, or its open time while open). */
    public static Map<Integer, Long> lastProfits(Iterable<FlipV2> flips) {
        Map<Integer, Long> out = new HashMap<>();
        Map<Integer, Integer> at = new HashMap<>();
        if (flips == null) {
            return out;
        }
        for (FlipV2 f : flips) {
            if (f == null || f.isDeleted() || f.getItemId() <= 0) {
                continue;
            }
            int t = f.getClosedTime() > 0 ? f.getClosedTime() : f.getOpenedTime();
            Integer seen = at.get(f.getItemId());
            if (seen == null || t > seen) {
                at.put(f.getItemId(), t);
                out.put(f.getItemId(), f.getProfit());
            }
        }
        return out;
    }
}
