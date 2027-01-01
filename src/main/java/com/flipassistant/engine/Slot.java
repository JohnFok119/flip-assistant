package com.flipassistant.engine;

import lombok.*;

/** One Grand Exchange slot: empty, or holding an offer. */
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class Slot
{
	public final boolean empty;
	public final int itemId;
	public final boolean buy;
	public final long price;
	public final long quantity;
	public final long filledQuantity;
	public final long placedTimeSec;
	public final double expectedFillHours;
	/** True when the slot has items or gp waiting to be collected. */
	public final boolean hasUncollected;
	/** True when the offer is over: fully bought or sold, or cancelled. A partly filled running offer is not. */
	public final boolean finished;
	/** Epoch seconds of the most recent fill on this offer. 0 = none seen. */
	public final long lastFillSec;
	/** Average buy price per unit of the units in a SELL offer, or null when unknown. */
	@With
	public final Long avgBuyPrice;
	/** Position in the GE (0 to 7), or -1 when not known. Skips of a re-price, cancel or collect use it. */
	@With
	public final int index;
	/** Epoch seconds of the latest buy fill of this item (for a SELL offer's stop-loss check). 0 = unknown. */
	@With
	public final long lastBuyFillSec;
	/** Epoch seconds of the first buy fill of the holding behind a SELL offer's units. 0 = unknown. */
	@With
	public final long firstBuyFillSec;
	/** The sell price aimed for when a SELL offer's units were bought. 0 = unknown. */
	@With
	public final long targetSell;

	private Slot(boolean empty, int itemId, boolean buy, long price, long quantity, long filledQuantity,
		long placedTimeSec, double expectedFillHours, boolean hasUncollected, boolean finished, long lastFillSec,
		Long avgBuyPrice)
	{
		this(empty, itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours, hasUncollected,
			finished, lastFillSec, avgBuyPrice, -1, 0L, 0L, 0L);
	}

	public static Slot empty()
	{
		return new Slot(true, 0, false, 0, 0, 0, 0, 0, false, false, 0, null);
	}

	public static Slot offer(int itemId, boolean buy, long price, long quantity, long filledQuantity,
		long placedTimeSec, double expectedFillHours, boolean hasUncollected, boolean finished, long lastFillSec)
	{
		return new Slot(false, itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours,
			hasUncollected, finished, lastFillSec, null);
	}

	/** An offer that is not completely filled yet. */
	public boolean isActive()
	{
		return !empty && filledQuantity < quantity;
	}
}
