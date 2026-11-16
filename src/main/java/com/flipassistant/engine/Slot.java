package com.flipassistant.engine;

/** One Grand Exchange slot: empty, or holding an offer. */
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
	public final Long avgBuyPrice;
	/** Position in the GE (0 to 7), or -1 when not known. Skips of a re-price, cancel or collect use it. */
	public final int index;
	/** Epoch seconds of the latest buy fill of this item (for a SELL offer's stop-loss check). 0 = unknown. */
	public final long lastBuyFillSec;
	/** Epoch seconds of the first buy fill of the holding behind a SELL offer's units. 0 = unknown. */
	public final long firstBuyFillSec;

	private Slot(boolean empty, int itemId, boolean buy, long price, long quantity, long filledQuantity,
		long placedTimeSec, double expectedFillHours, boolean hasUncollected, boolean finished, long lastFillSec,
		Long avgBuyPrice)
	{
		this(empty, itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours, hasUncollected,
			finished, lastFillSec, avgBuyPrice, -1, 0L, 0L);
	}

	private Slot(boolean empty, int itemId, boolean buy, long price, long quantity, long filledQuantity,
		long placedTimeSec, double expectedFillHours, boolean hasUncollected, boolean finished, long lastFillSec,
		Long avgBuyPrice, int index, long lastBuyFillSec, long firstBuyFillSec)
	{
		this.firstBuyFillSec = firstBuyFillSec;
		this.index = index;
		this.lastBuyFillSec = lastBuyFillSec;
		this.empty = empty;
		this.itemId = itemId;
		this.buy = buy;
		this.price = price;
		this.quantity = quantity;
		this.filledQuantity = filledQuantity;
		this.placedTimeSec = placedTimeSec;
		this.expectedFillHours = expectedFillHours;
		this.hasUncollected = hasUncollected;
		this.finished = finished;
		this.lastFillSec = lastFillSec;
		this.avgBuyPrice = avgBuyPrice;
	}

	public static Slot empty()
	{
		return new Slot(true, 0, false, 0, 0, 0, 0, 0, false, false, 0, null);
	}

	/** An offer whose finished state is worked out from its fill: finished once filled to its quantity. */
	public static Slot offer(int itemId, boolean buy, long price, long quantity, long filledQuantity,
		long placedTimeSec, double expectedFillHours, boolean hasUncollected)
	{
		return offer(itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours, hasUncollected,
			filledQuantity >= quantity);
	}

	public static Slot offer(int itemId, boolean buy, long price, long quantity, long filledQuantity,
		long placedTimeSec, double expectedFillHours, boolean hasUncollected, boolean finished)
	{
		return offer(itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours, hasUncollected,
			finished, 0);
	}

	public static Slot offer(int itemId, boolean buy, long price, long quantity, long filledQuantity,
		long placedTimeSec, double expectedFillHours, boolean hasUncollected, boolean finished, long lastFillSec)
	{
		return new Slot(false, itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours,
			hasUncollected, finished, lastFillSec, null);
	}

	/** A copy of this slot carrying the average buy price of its units (null = unknown). */
	public Slot withAvgBuyPrice(Long avgBuyPrice)
	{
		return new Slot(empty, itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours,
			hasUncollected, finished, lastFillSec, avgBuyPrice, index, lastBuyFillSec, firstBuyFillSec);
	}

	/** A copy of this slot carrying the latest buy fill time of its item (0 = unknown). */
	public Slot withLastBuyFillSec(long lastBuyFillSec)
	{
		return new Slot(empty, itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours,
			hasUncollected, finished, lastFillSec, avgBuyPrice, index, lastBuyFillSec, firstBuyFillSec);
	}

	/** A copy of this slot carrying the first buy fill time of its holding (0 = unknown). */
	public Slot withFirstBuyFillSec(long firstBuyFillSec)
	{
		return new Slot(empty, itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours,
			hasUncollected, finished, lastFillSec, avgBuyPrice, index, lastBuyFillSec, firstBuyFillSec);
	}

	/** A copy of this slot carrying its position in the GE (0 to 7). */
	public Slot withIndex(int index)
	{
		return new Slot(empty, itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours,
			hasUncollected, finished, lastFillSec, avgBuyPrice, index, lastBuyFillSec, firstBuyFillSec);
	}

	/** An offer that is not completely filled yet. */
	public boolean isActive()
	{
		return !empty && filledQuantity < quantity;
	}
}
