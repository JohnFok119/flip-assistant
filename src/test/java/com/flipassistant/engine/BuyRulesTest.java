package com.flipassistant.engine;

import org.junit.Test;

import java.util.*;
import java.util.function.IntFunction;

import static com.flipassistant.engine.EngineTestData.*;
import static org.junit.Assert.*;

/** Guard G8: the record of the past week, and what it does to the ranking and the size of a buy. */
public class BuyRulesTest
{
	private static final long NOW_HOUR = 500_000L;

	/** The record of an item whose hour t (0 = oldest) had this {high, low}; null = no trades. */
	private static Double record(IntFunction<long[]> prices)
	{
		List<ItemHistory.Bucket> rows = new ArrayList<>();
		for (int t = 0; t < BuyRules.HOURS; t++)
		{
			long[] p = prices.apply(t);
			if (p != null)
			{
				rows.add(new ItemHistory.Bucket((NOW_HOUR - BuyRules.HOURS + t) * 3600, p[0], p[1]));
			}
		}
		// a few minutes into the hour, as in the plugin
		return ItemHistory.of(null, rows, NOW_HOUR * 3600 + 200, 7).recordPct;
	}

	@Test
	public void aSteadyMarginEarnsTheMarginAfterTax()
	{
		// each of 168 flips: buy 1001, sell 1099, tax 21; pulled towards zero by 10 pretend flips
		assertEquals(168 * (100.0 * (1099 - 21 - 1001) / 1001) / 178, record(t -> new long[] {1100, 1000}), 1e-9);
	}

	@Test
	public void badWeeksGiveNoRecord()
	{
		assertNull("tax eats the margin", record(t -> new long[] {1010, 1000}));
		assertNull("too few prices", record(t -> t % 12 == 0 ? new long[] {1100, 1000} : null));
		assertNull("jumps 5% every hour", record(t -> t % 2 == 0 ? new long[] {1100, 1000} : new long[] {1155, 1050}));
		assertNull("up over 30% in a week", record(t -> new long[] {11_000 + 25 * t, 10_000 + 25 * t}));
		// a wide margin every hour, but the price falls so fast that the units never sell for it
		assertNull("falling", record(t -> new long[] {103_500 - 150 * t, 100_000 - 150 * t}));
	}

	private static Settings settings(boolean on)
	{
		Settings m = medium();
		return new Settings(m.risk, m.horizon, m.minProfit, m.minMarginPercent, m.f2pOnly, m.sellOnly, m.blockedItemIds,
			null, null, null, m.skippedItemIds, m.skippedKeys,
			GuardModes.defaults().with(GuardModes.Guard.G8, on ? GuardMode.ON : GuardMode.OFF), Set.of(1, 2, 3, 4), true);
	}

	private static ItemMarket withRecord(int id, long high, Double record)
	{
		return item(id, 1000, high).history(new ItemHistory(null, null, 0, 0, null, record)).build();
	}

	@Test
	public void onlyItemsWithARecordAndAModestMarginAreBought()
	{
		Market m = market(withRecord(1, 1100, 2.0), withRecord(2, 1110, null), withRecord(3, 1400, 2.0), item(4, 1000, 1100).build());
		List<Candidate> ranked = SuggestionEngine.rankCandidates(m, account(10_000_000), settings(true));
		assertEquals(1, ranked.size());
		assertEquals(1, ranked.get(0).itemId);
		assertEquals(4, SuggestionEngine.rankCandidates(m, account(10_000_000), settings(false)).size());
	}

	@Test
	public void aBuyIsATenthOfAtMostTenMillion()
	{
		ItemMarket m = item(1, 100_000, 110_000).volume1h(100_000, 100_000).build();
		assertEquals(9, EngineOverloads.evaluate(m, NOW, 10_000_000, null, settings(true)).quantity);
		assertEquals(9, EngineOverloads.evaluate(m, NOW, 1_000_000_000, null, settings(true)).quantity);
		assertTrue(EngineOverloads.evaluate(m, NOW, 1_000_000_000, null, settings(false)).quantity > 9);
	}

	@Test
	public void playersDrawFromTheTenBest()
	{
		List<ItemMarket> items = new ArrayList<>();
		for (int id = 1; id <= 15; id++)
		{
			items.add(withRecord(id, 1100, id <= 10 ? 5.0 : 1.0));
		}
		Market m = new Market(NOW, items);
		List<Candidate> all = SuggestionEngine.rankCandidates(m, account(10_000_000), medium());
		Map<Integer, Integer> first = new TreeMap<>();
		Random players = new Random(1);
		for (int i = 0; i < 5000; i++)
		{
			List<Candidate> ranked = BuyRules.rank(all, m, players.nextLong());
			assertEquals(15, ranked.size());
			first.merge(ranked.get(0).itemId, 1, Integer::sum);
		}
		assertEquals(Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), first.keySet());
		for (int times : first.values())
		{
			assertEquals("an even draw " + first, 500, times, 100);
		}
	}
}
