package com.flipassistant.engine;

import static com.flipassistant.engine.EngineTestData.NOW;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

/** The Long horizon (timed by the bundled wait stats) and guard G7 (fill odds). */
public class WaitStatsHorizonTest
{
	private static final long CASH = 1_000_000L;
	private static final int ITEM = 1;

	private static WaitStats stats(double p1h, double p8h, double p24h, Double medianHours)
	{
		Map<Integer, WaitStats.WaitStat> m = new HashMap<>();
		m.put(ITEM, new WaitStats.WaitStat(p1h, p8h, p24h, medianHours, 1.0, 1000));
		return new WaitStats(m);
	}

	private static Settings settings(Horizon horizon, GuardMode g7)
	{
		GuardModes modes = GuardModes.defaults().with(GuardModes.Guard.G7, g7);
		Settings base = EngineTestData.medium();
		return new Settings(base.risk, horizon, 0, 0.0, false, false, Collections.<Integer>emptySet(), null, null,
			null, Collections.<Integer>emptySet(), Collections.<SkipKey>emptySet(), modes,
			Collections.<Integer>emptySet(), false);
	}

	private static Candidate eval(Horizon horizon, GuardMode g7, WaitStats ws)
	{
		return EngineOverloads.evaluate(EngineTestData.item(ITEM).build(), NOW, CASH, CASH, 0L, null,
			settings(horizon, g7), null, ws);
	}

	// ---------------------------------------------------------------- Long

	@Test
	public void longQualifiesAndUsesMedianHoursAsTheCycle()
	{
		Candidate c = eval(Horizon.LONG, GuardMode.SHADOW, stats(0.1, 0.2, 0.6, 6.0));
		assertNull(c.rejection);
		assertEquals(6.0, c.cycleHours, 1e-9);
		assertEquals(c.netMargin * (double) c.quantity / 6.0, c.gpPerSlotHour, 1e-6);
		// sized on 24 h of volume: 10% of 1000 an hour x 24 = 2400, capped by the share of capital (20% of 1m / 1001 = 199)
		assertEquals(199, c.quantity);
	}

	@Test
	public void longPricesLikeSwing()
	{
		ItemMarket m = EngineTestData.item(ITEM, 1000, 1100).build();
		assertEquals(ItemEvaluator.buyPrice(m, Horizon.SWING), ItemEvaluator.buyPrice(m, Horizon.LONG));
		assertEquals(ItemEvaluator.sellPrice(m, Horizon.SWING), ItemEvaluator.sellPrice(m, Horizon.LONG));
	}

	@Test
	public void longRejectedWhenP24hIsLow()
	{
		assertEquals(ReasonCode.WAIT_STATS_LOW_FILL, eval(Horizon.LONG, GuardMode.SHADOW, stats(0.9, 0.9, 0.59, 2.0)).rejection);
	}

	@Test
	public void longAcceptsP24hExactlyAtTheMinimum()
	{
		assertNull(eval(Horizon.LONG, GuardMode.SHADOW, stats(0.0, 0.0, EngineDefaults.WAIT_MIN_P, 2.0)).rejection);
	}

	@Test
	public void longRejectedWhenTheItemHasNoStat()
	{
		assertEquals(ReasonCode.WAIT_STATS_LOW_FILL, eval(Horizon.LONG, GuardMode.SHADOW, WaitStats.empty()).rejection);
		assertEquals(ReasonCode.WAIT_STATS_LOW_FILL, eval(Horizon.LONG, GuardMode.SHADOW, null).rejection);
	}

	@Test
	public void longRejectedWhenMedianHoursIsMissingOrNotPositive()
	{
		assertEquals(ReasonCode.WAIT_STATS_LOW_FILL, eval(Horizon.LONG, GuardMode.SHADOW, stats(1, 1, 1, null)).rejection);
		assertEquals(ReasonCode.WAIT_STATS_LOW_FILL, eval(Horizon.LONG, GuardMode.SHADOW, stats(1, 1, 1, 0.0)).rejection);
	}

	@Test
	public void longMedianOverTheLongCapIsTooLong()
	{
		assertEquals(ReasonCode.CYCLE_TOO_LONG, eval(Horizon.LONG, GuardMode.SHADOW, stats(1, 1, 1, 30.0)).rejection);
	}

	@Test
	public void longIsNotSubjectToG7()
	{
		// p1h and p8h are low, but Long has its own rule (p24h)
		assertNull(eval(Horizon.LONG, GuardMode.ON, stats(0.0, 0.0, 0.9, 2.0)).rejection);
	}

	@Test
	public void thinItemUnderLongSizesLikeSwingButKeepsTheLongCycleCap()
	{
		// thin (40 an hour per side), stable: priced from the 1h averages, 10% share cap (10 of 105m / 1,000,001), volume
		// cap on Swing's 4 h = 16, so 10 units
		ItemMarket thin = ItemMarket.builder(ITEM).latestLow(1_005_000L, NOW - 60).latestHigh(1_095_000L, NOW - 60)
			.avg1h(1_100_000L, 1_000_000L).volume1h(40, 40).buyLimit(1000L).build();
		Candidate c = EngineOverloads.evaluate(thin, NOW, 105_000_000L, 105_000_000L, 0L, null,
			settings(Horizon.LONG, GuardMode.OFF), null, stats(0.1, 0.1, 0.9, 20.0));
		// 20 h is over Swing's 8 h cap but within Long's 24 h, so it is not CYCLE_TOO_LONG
		assertNull(c.rejection);
		assertEquals(10, c.quantity);
		assertEquals(20.0, c.cycleHours, 1e-9);
	}

	@Test
	public void quickAndSwingIgnoreWaitStats()
	{
		for (Horizon h : new Horizon[] {Horizon.QUICK, Horizon.SWING})
		{
			Candidate withEmpty = eval(h, GuardMode.SHADOW, WaitStats.empty());
			Candidate withStats = eval(h, GuardMode.SHADOW, stats(0.0, 0.0, 0.0, 99.0));
			assertNull(withEmpty.rejection);
			assertEquals(withEmpty.quantity, withStats.quantity);
			assertEquals(withEmpty.cycleHours, withStats.cycleHours, 0.0);
		}
	}

	@Test
	public void marketWaitStatsDefaultToEmptyAndSurviveWithItems()
	{
		Market plain = new Market(NOW, Collections.<ItemMarket>emptyList());
		assertSame(WaitStats.empty(), plain.waitStats);
		WaitStats ws = stats(0.5, 0.5, 0.5, 1.0);
		Market with = new Market(NOW, Collections.<ItemMarket>emptyList(), ws);
		assertSame(ws, with.withItems(Collections.singletonList(EngineTestData.item(ITEM).build())).waitStats);
		assertSame(WaitStats.empty(), new Market(NOW, Collections.<ItemMarket>emptyList(), null).waitStats);
	}

	// ---------------------------------------------------------------- G7

	@Test
	public void g7OnBlocksQuickOnLowP1h()
	{
		assertEquals(ReasonCode.GUARD_FILL_ODDS, eval(Horizon.QUICK, GuardMode.ON, stats(0.59, 0.99, 0.99, 1.0)).rejection);
	}

	@Test
	public void g7QuickReadsP1hNotP8h()
	{
		assertNull(eval(Horizon.QUICK, GuardMode.ON, stats(0.6, 0.0, 0.0, 1.0)).rejection);
	}

	@Test
	public void g7OnBlocksSwingOnLowP8h()
	{
		assertEquals(ReasonCode.GUARD_FILL_ODDS, eval(Horizon.SWING, GuardMode.ON, stats(0.99, 0.59, 0.99, 1.0)).rejection);
	}

	@Test
	public void g7SwingReadsP8hNotP1h()
	{
		assertNull(eval(Horizon.SWING, GuardMode.ON, stats(0.0, 0.6, 0.0, 1.0)).rejection);
	}

	@Test
	public void g7ShadowAndOffNeverChangeAnything()
	{
		for (GuardMode mode : new GuardMode[] {GuardMode.SHADOW, GuardMode.OFF})
		{
			assertNull(eval(Horizon.QUICK, mode, stats(0.0, 0.0, 0.0, 1.0)).rejection);
			assertNull(eval(Horizon.SWING, mode, stats(0.0, 0.0, 0.0, 1.0)).rejection);
		}
	}

	@Test
	public void g7MissingStatIsNeverBlocked()
	{
		assertNull(eval(Horizon.QUICK, GuardMode.ON, WaitStats.empty()).rejection);
		assertNull(eval(Horizon.SWING, GuardMode.ON, WaitStats.empty()).rejection);
	}
}
