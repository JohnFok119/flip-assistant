package com.flipassistant.alch;

/**
 * One High Level Alchemy cast and what it really earned. This is the line of {@code acc_<hash>_alch_log.jsonl}.
 *
 * <p>profit = highalch - itemCost - natureCost. Alching has no Grand Exchange tax. When the item cost or the rune
 * price is not known ({@link #UNKNOWN}) the cast counts as gross only: {@code profit} is 0 and {@link #isCostKnown()}
 * is false, so the screens can flag it.
 */
public final class AlchCast {

    /** Marks a cost that could not be worked out. */
    public static final long UNKNOWN = -1L;

    /** Epoch seconds of the cast. */
    public final long ts;
    public final int itemId;
    public final long highalch;
    /** What the item cost the player, or {@link #UNKNOWN}. */
    public final long itemCost;
    /** The nature rune price, or {@link #UNKNOWN}. */
    public final long natureCost;
    /** Real profit; 0 when a cost is unknown. */
    public final long profit;

    public AlchCast(long ts, int itemId, long highalch, long itemCost, long natureCost, long profit) {
        this.ts = ts;
        this.itemId = itemId;
        this.highalch = highalch;
        this.itemCost = itemCost;
        this.natureCost = natureCost;
        this.profit = profit;
    }

    /**
     * Prices one cast.
     *
     * @param trackedAvgBuy the average price the player paid through the Grand Exchange, or null / not positive when unknown
     * @param geLow         the current Grand Exchange instant-sell price (latest low), or null
     * @param natureLow     the current latest low of a nature rune, or null
     */
    public static AlchCast price(long ts, int itemId, long highalch, Long trackedAvgBuy, Integer geLow, Integer natureLow) {
        long cost = UNKNOWN;
        if (trackedAvgBuy != null && trackedAvgBuy > 0) {
            cost = trackedAvgBuy;
        } else if (geLow != null && geLow > 0) {
            cost = geLow;
        }
        long nature = natureLow != null && natureLow > 0 ? natureLow : UNKNOWN;
        long profit = cost >= 0 && nature >= 0 ? highalch - cost - nature : 0L;
        return new AlchCast(ts, itemId, highalch, cost, nature, profit);
    }

    /** True when both the item cost and the rune price were known, so {@link #profit} is a real profit. */
    public boolean isCostKnown() {
        return itemCost >= 0 && natureCost >= 0;
    }
}
