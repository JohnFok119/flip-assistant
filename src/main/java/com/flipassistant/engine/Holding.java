package com.flipassistant.engine;

/** Units of an item the player holds (not already in a sell offer) and what they paid per unit. */
public final class Holding
{
	public final int itemId;
	public final long quantity;
	public final long buyPrice;
	/** Epoch seconds of the most recent buy fill of this item. 0 = unknown. */
	public final long lastBuyFillSec;
	/** Epoch seconds of the first buy fill of this holding (when it was empty before). 0 = unknown. */
	public final long firstBuyFillSec;

	public Holding(int itemId, long quantity, long buyPrice)
	{
		this(itemId, quantity, buyPrice, 0L);
	}

	public Holding(int itemId, long quantity, long buyPrice, long lastBuyFillSec)
	{
		this(itemId, quantity, buyPrice, lastBuyFillSec, 0L);
	}

	public Holding(int itemId, long quantity, long buyPrice, long lastBuyFillSec, long firstBuyFillSec)
	{
		this.firstBuyFillSec = firstBuyFillSec;
		this.itemId = itemId;
		this.quantity = quantity;
		this.buyPrice = buyPrice;
		this.lastBuyFillSec = lastBuyFillSec;
	}
}
