package com.flipassistant.engine;

import org.junit.Test;

import static com.flipassistant.engine.EngineTestData.NOW;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The interim confidence: freshness x volumeFactor x liquidity x stability x spreadFactor, capped. */
public class ConfidenceTest
{
	private static final double D = 1e-9;

	/** Fresh, 5000 units/h each side, latest = average, 2% spread. */
	private static ItemMarket.Builder good()
	{
		return ItemMarket.builder(1)
			.latestLow(1000L, NOW - 60)
			.latestHigh(1020L, NOW - 60)
			.avg1h(1020L, 1000L)
			.volume1h(5000, 5000);
	}

	private static double conf(ItemMarket m)
	{
		return ItemEvaluator.confidence(m, NOW, 10);
	}

	@Test
	public void liquidStableTightItemScoresHighButNotAboveTheCap()
	{
		double c = conf(good().build());
		assertTrue(c > 0.9);
		assertEquals(EngineDefaults.CONFIDENCE_MAX, c, D);
	}

	@Test
	public void thinItemScoresLowerThanALiquidOne()
	{
		double thin = conf(good().volume1h(20, 20).build());
		double liquid = conf(good().volume1h(1000, 1000).build());
		assertTrue(thin < liquid);
		// volumeFactor 20 / (4 * 10) = 0.5, liquidity log10(21) / log10(1001)
		assertEquals(0.5 * Math.log10(21) / Math.log10(1001), thin, D);
	}

	@Test
	public void latestLowOffItsAverageScoresLower()
	{
		double onAverage = conf(good().build());
		// latest low 8% under its 1h average: stability 0.2 (spread also widens, so it is lower still)
		double off = conf(good().latestLow(920L, NOW - 60).avg1h(1020L, 1000L).build());
		assertTrue(off < onAverage);
		assertTrue(off < 0.3);
	}

	@Test
	public void wideSpreadScoresLowerThanATightOne()
	{
		double tight = conf(good().build()); // 2% spread, no penalty
		double wide = conf(good().latestHigh(1250L, NOW - 60).avg1h(1250L, 1000L).build()); // 25%
		assertTrue(wide < tight);
		assertEquals(1.0 / (1.0 + 0.22 / 0.10), wide, D);
	}

	@Test
	public void missingAveragesTakeTheHalfStabilityPath()
	{
		double missing = conf(good().avg1h(null, null).build());
		assertEquals(0.5, missing, D); // every other part is 1 at 2% spread and 5000 units/h
	}

	@Test
	public void nothingExceedsTheCap()
	{
		long[] volumes = {1, 50, 1000, 100_000, 10_000_000};
		for (long v : volumes)
		{
			assertTrue(conf(good().volume1h(v, v).build()) <= EngineDefaults.CONFIDENCE_MAX + D);
		}
		assertTrue(ItemEvaluator.confidence(good().volume1h(10_000_000, 10_000_000).build(), NOW, 1)
			<= EngineDefaults.CONFIDENCE_MAX + D);
	}
}
