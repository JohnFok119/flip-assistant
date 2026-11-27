package com.flipassistant.engine;

import org.junit.Test;

import static com.flipassistant.engine.EngineTestData.BUCKET_START;
import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.settings;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** A buy is not suggested on a price spike or a thin market (the live Bananas(5) case). */
public class SpikeGuardTest
{
	private static Settings swingHigh()
	{
		return settings(RiskLevel.HIGH, Horizon.SWING);
	}

	/** The logged Bananas(5) numbers: high 1795, low 744, 5m high volume 20 and no 5m low print, 1h high 1857 / 1h low 703. */
	private static ItemMarket bananas()
	{
		return ItemMarket.builder(5416)
			.latestHigh(1795L, NOW - 100).latestLow(744L, NOW - 50)
			.avg1h(1857L, 703L).volume1h(350, 420)
			.fiveMin(null, 1795L, BUCKET_START).volume5m(20, 0)
			.buyLimit(600L).build();
	}

	@Test
	public void theLoggedBananasCaseIsRejected()
	{
		ItemMarket m = bananas();
		assertEquals(ReasonCode.SPIKE_OR_THIN, ItemEvaluator.itemRejection(m, NOW, swingHigh()));
		Candidate c = EngineOverloads.evaluate(m, NOW, 5_000_000, null, swingHigh());
		assertEquals(ReasonCode.SPIKE_OR_THIN, c.rejection);
		assertEquals(0, SuggestionEngine.rankCandidates(market(m), account(5_000_000), swingHigh()).size());
	}

	@Test
	public void aNormalLiquidItemStillPasses()
	{
		ItemMarket m = item(1000).fiveMin(1000L, 1100L, BUCKET_START).volume5m(100, 100).build();
		assertNull(ItemEvaluator.itemRejection(m, NOW, swingHigh()));
		assertEquals(1, SuggestionEngine.rankCandidates(market(m), account(5_000_000), swingHigh()).size());
	}

	@Test
	public void ruleAHugeMarginOnThinFiveMinuteVolume()
	{
		// buy 1001 / sell 1999: margin above 50% of the buy; both 5m sides printed but only 2 units each
		ItemMarket thin = item(1000, 1000, 2000).fiveMin(1000L, 2000L, BUCKET_START).volume5m(2, 2).build();
		assertEquals(ReasonCode.SPIKE_OR_THIN, ItemEvaluator.itemRejection(thin, NOW, swingHigh()));
		ItemMarket busy = item(1000, 1000, 2000).fiveMin(1000L, 2000L, BUCKET_START).volume5m(500, 500).build();
		assertNull(ItemEvaluator.itemRejection(busy, NOW, swingHigh()));
	}

	@Test
	public void ruleCLatestHighFarAboveTheHourlyAverage()
	{
		// latest high 1500 is more than 1.3x the 1h average high 1100
		ItemMarket m = item(1000).latestHigh(1500L, NOW - 60).build();
		assertEquals(ReasonCode.SPIKE_OR_THIN, ItemEvaluator.itemRejection(m, NOW, swingHigh()));
	}

	@Test
	public void ruleDAFiveMinuteSideWithNoPrints()
	{
		ItemMarket noLow = item(1000).fiveMin(null, 1100L, BUCKET_START).volume5m(100, 0).build();
		assertEquals(ReasonCode.SPIKE_OR_THIN, ItemEvaluator.itemRejection(noLow, NOW, swingHigh()));
		ItemMarket noHigh = item(1000).fiveMin(1000L, null, BUCKET_START).volume5m(0, 100).build();
		assertEquals(ReasonCode.SPIKE_OR_THIN, ItemEvaluator.itemRejection(noHigh, NOW, swingHigh()));
		// no 5m bucket at all is not "no prints": it is unknown, and the other rules decide
		assertNull(ItemEvaluator.itemRejection(item(1000).build(), NOW, swingHigh()));
	}
}
