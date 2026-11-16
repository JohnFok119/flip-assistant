package com.flipassistant.engine;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.buyOffer;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.util.Collections;
import org.junit.Test;

/** A Long buy has its own, longer waits before a re-price (4 h) or a market-move cancel (4 h ran away, 8 h margin gone). */
public class LongWaitsTest
{
	private static Settings settings(Horizon h)
	{
		return new Settings(RiskLevel.MEDIUM, h, 100, false, false, Collections.<Integer>emptySet());
	}

	private static Market market(long low, long high)
	{
		ItemMarket m = item(1000, low, high).latestLow(low, NOW - 60).latestHigh(high, NOW - 60).build();
		return new Market(NOW, Collections.singletonList(m));
	}

	private static Account bid(long price, double minutes)
	{
		return account(0, slots(buyOffer(1000, price, 10, 0, minutes / 60.0, 0.1)), held());
	}

	@Test
	public void ranAwayBuyIsKeptByLongUntilFourHoursButCancelledBySwingAt31Minutes()
	{
		Market ranAway = market(1000, 1002); // buy 1001 vs bid 940, and a raise earns nothing
		assertEquals(SuggestionType.ABORT, SuggestionEngine.suggest(ranAway, bid(940, 31), settings(Horizon.SWING)).type);
		assertEquals(SuggestionType.WAIT, SuggestionEngine.suggest(ranAway, bid(940, 31), settings(Horizon.LONG)).type);
		assertEquals(SuggestionType.WAIT, SuggestionEngine.suggest(ranAway, bid(940, 239), settings(Horizon.LONG)).type);
		assertEquals(SuggestionType.ABORT, SuggestionEngine.suggest(ranAway, bid(940, 241), settings(Horizon.LONG)).type);
	}

	@Test
	public void profitableRaiseIsNotDueForLongBefore4Hours()
	{
		Market up = market(1000, 1100); // raise to 1001 still earns
		assertEquals(SuggestionType.MODIFY, SuggestionEngine.suggest(up, bid(940, 31), settings(Horizon.SWING)).type);
		assertEquals(SuggestionType.WAIT, SuggestionEngine.suggest(up, bid(940, 31), settings(Horizon.LONG)).type);
		assertEquals(SuggestionType.WAIT, SuggestionEngine.suggest(up, bid(940, 239), settings(Horizon.LONG)).type);
		assertEquals(SuggestionType.MODIFY, SuggestionEngine.suggest(up, bid(940, 241), settings(Horizon.LONG)).type);
	}

	@Test
	public void marginGoneBuyIsKeptByLongUntilEightHours()
	{
		Market flat = market(1000, 1003); // buy 1001, sell 1002: no profit at a 1001 bid
		assertEquals(SuggestionType.ABORT, SuggestionEngine.suggest(flat, bid(1001, 61), settings(Horizon.SWING)).type);
		assertNotEquals(SuggestionType.ABORT, SuggestionEngine.suggest(flat, bid(1001, 7 * 60), settings(Horizon.LONG)).type);
		assertEquals(SuggestionType.ABORT, SuggestionEngine.suggest(flat, bid(1001, 8 * 60 + 1), settings(Horizon.LONG)).type);
	}
}
