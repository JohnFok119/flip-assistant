package com.flipassistant.engine;

import org.junit.Test;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Thin items (thinner side under 50 units an hour) are allowed when stable: priced from the 1h averages only,
 * sized and timed like a Swing flip, and capped at 10% of total capital. A recent price spike skips them.
 */
public class ThinItemGuardTest
{
	/** A thin, wide-spread item (about 10% between the hourly averages) whose latest prices sit on the averages. */
	private static ItemMarket.Builder stableThin()
	{
		return ItemMarket.builder(7000)
			.latestLow(1_005_000L, NOW - 60)   // 0.5% above the 1h avg low
			.latestHigh(1_095_000L, NOW - 60)  // 0.45% under the 1h avg high
			.avg1h(1_100_000L, 1_000_000L)
			.volume1h(40, 40)
			.buyLimit(1000L);
	}

	@Test
	public void aStableThinItemBuysAtTheAveragePricesWithTheTenPercentCap()
	{
		ItemMarket m = stableThin().build();
		assertNull(ItemEvaluator.itemRejection(m, NOW, medium()));
		// 105m of capital: medium's 20% would allow 21 units (volume cap 16), the thin 10% cap allows 10
		Suggestion s = EngineOverloads.suggest(market(m), account(105_000_000), medium());
		assertEquals(SuggestionType.BUY, s.type);
		assertEquals(1_000_001, s.price);  // 1h avg low + 1, not the latest low 1,005,000
		assertEquals(10, s.quantity);
		Candidate c = EngineOverloads.evaluate(m, NOW, 105_000_000, null, medium());
		assertEquals(1_099_999, c.sellPrice);  // 1h avg high - 1
	}

	@Test
	public void aThinItemWithALatestLowSpikeIsSkipped()
	{
		ItemMarket m = stableThin().latestLow(940_000L, NOW - 60).build();  // 6% under the 1h avg low
		assertEquals(ReasonCode.THIN_PRICE_SPIKE, ItemEvaluator.itemRejection(m, NOW, medium()));
		assertEquals(0, SuggestionEngine.rankCandidates(market(m), account(105_000_000), medium()).size());
	}

	@Test
	public void aThinItemWithALatestHighSpikeIsSkipped()
	{
		ItemMarket m = stableThin().latestHigh(1_160_000L, NOW - 60).build();  // 5.5% over the 1h avg high
		assertEquals(ReasonCode.THIN_PRICE_SPIKE, ItemEvaluator.itemRejection(m, NOW, medium()));
	}

	@Test
	public void aThinItemWithoutHourlyAveragesIsSkipped()
	{
		ItemMarket m = stableThin().avg1h(null, null).build();
		assertEquals(ReasonCode.THIN_PRICE_SPIKE, ItemEvaluator.itemRejection(m, NOW, medium()));
	}

	@Test
	public void theSameSpikeOnAnItemThatTradesOftenIsNotSkipped()
	{
		ItemMarket m = stableThin().latestLow(940_000L, NOW - 60).volume1h(1000, 1000).build();
		assertNull(ItemEvaluator.itemRejection(m, NOW, medium()));
	}

	@Test
	public void aThinItemWithAThreeHourCycleIsAllowedUnderQuick()
	{
		// 40 units an hour each side; the Swing 4 h window lets 16 units in, a 3.2 h cycle
		ItemMarket m = item(1000).volume1h(40, 40).build();
		Candidate c = EngineOverloads.evaluate(m, NOW, 100_000_000, null, medium());
		assertEquals(Horizon.QUICK, medium().horizon);
		assertEquals(16, c.quantity);
		assertEquals(3.2, c.cycleHours, 1e-9);
		assertTrue(c.passes());
		assertEquals(SuggestionType.BUY, EngineOverloads.suggest(market(m), account(100_000_000), medium()).type);
	}

	@Test
	public void anItemThatTradesOftenKeepsTheQuickRulesAndShare()
	{
		ItemMarket m = stableThin().volume1h(1000, 1000).build();
		// priced from the latest prices again (higher of latest low and avg low), full 20% share, Quick volume window
		assertEquals(Long.valueOf(1_005_001L), ItemEvaluator.buyPrice(m, Horizon.QUICK));
		Candidate c = EngineOverloads.evaluate(m, NOW, 105_000_000, null, medium());
		assertEquals(20, c.quantity);  // 21m / 1,005,001
	}
}
