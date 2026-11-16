package com.flipassistant.local;

import com.flipassistant.engine.Horizon;

/** One row of the side panel's "Next up" list: a ranked BUY candidate that comes after the current suggestion. */
public final class NextUpEntry {
    public final int itemId;
    public final String name;
    public final long quantity;
    /** The buy price per item. */
    public final long buyPrice;
    /** Expected profit of the whole flip, after tax. */
    public final long expectedProfit;
    public final double cycleHours;
    /** 0 to 1. */
    public final double confidence;
    public final Horizon horizon;

    public NextUpEntry(int itemId, String name, long quantity, long buyPrice, long expectedProfit, double cycleHours,
                       double confidence, Horizon horizon) {
        this.itemId = itemId;
        this.name = name;
        this.quantity = quantity;
        this.buyPrice = buyPrice;
        this.expectedProfit = expectedProfit;
        this.cycleHours = cycleHours;
        this.confidence = confidence;
        this.horizon = horizon;
    }
}
