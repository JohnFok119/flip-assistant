package com.flipassistant.engine;

public final class Suggestion
{
	public final SuggestionType type;
	public final int itemId;
	public final long price;
	public final long quantity;
	public final Horizon horizon;
	public final long expectedProfit;
	public final double expectedCycleHours;
	public final double confidence;
	public final ReasonCode reason;
	/** For a COLLECT made to fund a buy: the gp waiting uncollected. 0 otherwise. */
	public final long collectGp;
	/** The exit rule behind a sell MODIFY (CUT_LOSS_DEEP_DROP or CUT_LOSS_WINDOW_OVER on the cut path); null otherwise. */
	public final ReasonCode exitReason;
	/** Guard G6 text for a BUY priced well above the guide price; null when none. */
	public final String warning;

	public Suggestion(SuggestionType type, int itemId, long price, long quantity, Horizon horizon,
		long expectedProfit, double expectedCycleHours, double confidence, ReasonCode reason)
	{
		this(type, itemId, price, quantity, horizon, expectedProfit, expectedCycleHours, confidence, reason, 0);
	}

	public Suggestion(SuggestionType type, int itemId, long price, long quantity, Horizon horizon,
		long expectedProfit, double expectedCycleHours, double confidence, ReasonCode reason, long collectGp)
	{
		this(type, itemId, price, quantity, horizon, expectedProfit, expectedCycleHours, confidence, reason, collectGp,
			null, null);
	}

	public Suggestion(SuggestionType type, int itemId, long price, long quantity, Horizon horizon,
		long expectedProfit, double expectedCycleHours, double confidence, ReasonCode reason, long collectGp,
		ReasonCode exitReason, String warning)
	{
		this.exitReason = exitReason;
		this.warning = warning;
		this.collectGp = collectGp;
		this.type = type;
		this.itemId = itemId;
		this.price = price;
		this.quantity = quantity;
		this.horizon = horizon;
		this.expectedProfit = expectedProfit;
		this.expectedCycleHours = expectedCycleHours;
		this.confidence = confidence;
		this.reason = reason;
	}

	static Suggestion wait(Horizon horizon)
	{
		return wait(horizon, ReasonCode.NOTHING_TO_DO);
	}

	static Suggestion wait(Horizon horizon, ReasonCode reason)
	{
		return new Suggestion(SuggestionType.WAIT, 0, 0, 0, horizon, 0, 0, 0, reason);
	}

	@Override
	public String toString()
	{
		return type + " item=" + itemId + " price=" + price + " qty=" + quantity + " " + horizon
			+ " profit=" + expectedProfit + " cycleH=" + expectedCycleHours + " conf=" + confidence + " " + reason;
	}
}
