package com.flipassistant.engine;

/** Short forms of ItemEvaluator.evaluate, Slot.offer and SuggestionEngine.suggest, kept for the tests. */
public final class EngineOverloads
{
	private EngineOverloads() {}

	/** Full evaluation of an item as a new flip, when the cash is all the capital there is. */
	public static Candidate evaluate(ItemMarket m, long nowSec, long cash, BuyLimitUsage usage, Settings s)
	{
		return evaluate(m, nowSec, cash, cash, usage, s);
	}

	/** Cash and total capital given; no exposure. */
	public static Candidate evaluate(ItemMarket m, long nowSec, long cash, long totalCapital, BuyLimitUsage usage,
		Settings s)
	{
		return evaluate(m, nowSec, cash, totalCapital, 0L, usage, s);
	}

	/** Also the gp already in this item. */
	public static Candidate evaluate(ItemMarket m, long nowSec, long cash, long totalCapital, long exposure,
		BuyLimitUsage usage, Settings s)
	{
		return evaluate(m, nowSec, cash, totalCapital, exposure, usage, s, null);
	}

	/** Also the nature rune market for guard G4 (null = unknown). */
	public static Candidate evaluate(ItemMarket m, long nowSec, long cash, long totalCapital, long exposure,
		BuyLimitUsage usage, Settings s, ItemMarket nature)
	{
		return evaluate(m, nowSec, cash, totalCapital, exposure, usage, s, nature, WaitStats.empty());
	}

	/** The full form. */
	public static Candidate evaluate(ItemMarket m, long nowSec, long cash, long totalCapital, long exposure,
		BuyLimitUsage usage, Settings s, ItemMarket nature, WaitStats waitStats)
	{
		return ItemEvaluator.evaluate(m, nowSec, cash, totalCapital, exposure, usage, s, nature, waitStats);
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

	/** The full form. */
	public static Slot offer(int itemId, boolean buy, long price, long quantity, long filledQuantity,
		long placedTimeSec, double expectedFillHours, boolean hasUncollected, boolean finished, long lastFillSec)
	{
		return Slot.offer(itemId, buy, price, quantity, filledQuantity, placedTimeSec, expectedFillHours,
			hasUncollected, finished, lastFillSec);
	}

	/** Suggest with a fresh ABORT memory. */
	public static Suggestion suggest(Market market, Account account, Settings settings)
	{
		return suggest(market, account, settings, new AbortHold());
	}

	/** The full form. */
	public static Suggestion suggest(Market market, Account account, Settings settings, AbortHold hold)
	{
		return SuggestionEngine.suggest(market, account, settings, hold);
	}
}
