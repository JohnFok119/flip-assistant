package com.flipassistant.engine;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.medium;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** Patient selling, the gentler loss cut and the steady price check (tasks/engine-replay/PLAN.md). */
public class SellPricingTest
{
	private static final long HOUR = 3600;

	private static ItemMarket usual(Long usualHigh)
	{
		return item(1000).history(new ItemHistory(null, null, 0, 24, null, usualHigh)).build();
	}

	private static long list(Horizon h, long market, long floor, long target, long hoursSinceBuy)
	{
		return SellPricing.list(usual(1200L), h, market, floor, target, NOW - hoursSinceBuy * HOUR, NOW);
	}

	@Test
	public void swingHoldsOutForTheBestOfMarketUsualAndTarget()
	{
		assertEquals(1199, list(Horizon.SWING, 1100, 1050, 1150, 1)); // the usual high, 1 gp under
		assertEquals(1250, list(Horizon.SWING, 1100, 1050, 1250, 1)); // the price aimed for
		assertEquals(1300, list(Horizon.SWING, 1300, 1050, 1250, 1)); // the market is better than both
	}

	@Test
	public void swingFollowsTheMarketAfterEightHours()
	{
		assertEquals(1250, list(Horizon.SWING, 1100, 1050, 1250, 8));
		assertEquals(1100, list(Horizon.SWING, 1100, 1050, 1250, 9));
		assertEquals("never under break-even", 1050, list(Horizon.SWING, 1000, 1050, 1250, 9));
	}

	@Test
	public void quickHoldsOutOnlyWhenTheMarketPriceIsALoss()
	{
		assertEquals(1100, list(Horizon.QUICK, 1100, 1050, 1250, 1));
		assertEquals(1199, list(Horizon.QUICK, 1000, 1050, 1250, 1));
		assertEquals(1050, list(Horizon.QUICK, 1000, 1050, 1250, 25));
	}

	@Test
	public void withoutABuyTimeOrAHistoryItIsTheMarketPrice()
	{
		assertEquals(1100, SellPricing.list(usual(1200L), Horizon.SWING, 1100, 1050, 1250, 0, NOW));
		assertEquals(1100, SellPricing.list(usual(null), Horizon.SWING, 1100, 1050, 0, NOW - HOUR, NOW));
		assertEquals(1100, SellPricing.list(item(1000).build(), Horizon.SWING, 1100, 1050, 0, NOW - HOUR, NOW));
	}

	@Test
	public void aLossIsCutAtTheMarketSellPriceNotTheDumpPrice()
	{
		ItemMarket m = item(1000, 900, 1000).build();
		assertEquals((long) ItemEvaluator.sellPrice(m, Horizon.SWING), SellPricing.cut(m, Horizon.SWING, 901));
		assertEquals("a dump price above it is kept", 5000, SellPricing.cut(m, Horizon.SWING, 5000));
	}

	@Test
	public void aMarginAboveTheUsualHighIsNotCountedOn()
	{
		// buy 1001, sell 1099, tax 21: margin 77
		assertEquals(77, evaluate(null).netMargin);
		assertEquals("a usual high above today's changes nothing", 77, evaluate(1200L).netMargin);
		assertEquals(1050 - 1001 - 21, evaluate(1050L).netMargin);
		assertEquals(ReasonCode.NON_POSITIVE_MARGIN, evaluate(1010L).rejection);
	}

	private static Candidate evaluate(Long usualHigh)
	{
		return EngineOverloads.evaluate(usual(usualHigh), NOW, 100_000, null, medium());
	}

	@Test
	public void theUsualHighIsTheMedianOfTheLastTwentyFourEndedHours()
	{
		long end = NOW - NOW % HOUR;
		List<ItemHistory.Bucket> rows = new ArrayList<>();
		for (int h = 1; h <= 30; h++)
		{
			// the last 24 hours at 100..123, older ones and the running hour far away
			rows.add(new ItemHistory.Bucket(end - h * HOUR, h <= 24 ? 99L + h : 9_999L, 50L));
		}
		rows.add(new ItemHistory.Bucket(end, 9_999L, 50L));
		assertEquals(Long.valueOf(112), ItemHistory.usualHigh24h(rows, NOW));
		assertNull("under 12 traded hours", ItemHistory.usualHigh24h(rows.subList(0, 11), NOW));
	}
}
