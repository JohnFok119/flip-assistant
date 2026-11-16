package com.flipassistant.engine;

/** The engine's evaluation of one item as a flip. {@link #rejection} is null when the item passes every filter. */
public final class Candidate
{
	public final int itemId;
	public final long buyPrice;
	public final long sellPrice;
	public final long tax;
	public final long netMargin;
	public final double roi;
	public final long quantity;
	public final double buyFillHours;
	public final double sellFillHours;
	public final double cycleHours;
	public final double gpPerSlotHour;
	public final double confidence;
	/** gpPerSlotHour * confidence. */
	public final double score;
	public final ReasonCode rejection;

	Candidate(int itemId, long buyPrice, long sellPrice, long tax, long netMargin, double roi, long quantity,
		double buyFillHours, double sellFillHours, double cycleHours, double gpPerSlotHour, double confidence,
		ReasonCode rejection)
	{
		this.itemId = itemId;
		this.buyPrice = buyPrice;
		this.sellPrice = sellPrice;
		this.tax = tax;
		this.netMargin = netMargin;
		this.roi = roi;
		this.quantity = quantity;
		this.buyFillHours = buyFillHours;
		this.sellFillHours = sellFillHours;
		this.cycleHours = cycleHours;
		this.gpPerSlotHour = gpPerSlotHour;
		this.confidence = confidence;
		this.score = gpPerSlotHour * confidence;
		this.rejection = rejection;
	}

	public boolean passes()
	{
		return rejection == null;
	}
}
