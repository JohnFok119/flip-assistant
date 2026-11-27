package com.flipassistant.local;

import lombok.AllArgsConstructor;
import com.flipassistant.engine.Horizon;

/** One row of the side panel's "Next up" list: a ranked BUY candidate that comes after the current suggestion. */
@AllArgsConstructor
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

}
