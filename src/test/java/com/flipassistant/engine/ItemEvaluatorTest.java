package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static com.flipassistant.engine.EngineTestData.settings;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ItemEvaluatorTest
{
	private static final double D = 1e-9;

	/** The cash is the whole capital here (no stock, offers or bank): total capital = cash. */
	private static Candidate eval(ItemMarket m, long cash, BuyLimitUsage usage, Settings s)
	{
		return EngineOverloads.evaluate(m, NOW, cash, cash, usage, s);
	}

	// ---- prices, margin, ROI ----

	@Test
	public void quickPricesUseLatestWithOneGpOffset()
	{
		ItemMarket m = item(1000).avg1h(1200L, 900L).build();
		assertEquals(1001L, (long) ItemEvaluator.buyPrice(m, Horizon.QUICK));
		assertEquals(1099L, (long) ItemEvaluator.sellPrice(m, Horizon.QUICK));
	}

	@Test
	public void quickSellReferenceIsTheLowerOfLatestHighAndHourAverage()
	{
		// spike: latest high 89 above the 1h average 86
		ItemMarket spike = item(562, 83, 89).avg1h(86L, 83L).build();
		assertEquals(85L, (long) ItemEvaluator.sellPrice(spike, Horizon.QUICK));
		// dip: latest high 80 under the 1h average 86 stays 80
		ItemMarket dip = item(562, 78, 80).avg1h(86L, 78L).build();
		assertEquals(79L, (long) ItemEvaluator.sellPrice(dip, Horizon.QUICK));
	}

	@Test
	public void quickBuyReferenceIsTheHigherOfLatestLowAndHourAverage()
	{
		ItemMarket dip = item(562, 80, 90).avg1h(90L, 84L).build();
		assertEquals(85L, (long) ItemEvaluator.buyPrice(dip, Horizon.QUICK));
		ItemMarket spikeUp = item(562, 86, 90).avg1h(90L, 84L).build();
		assertEquals(87L, (long) ItemEvaluator.buyPrice(spikeUp, Horizon.QUICK));
	}

	@Test
	public void quickFallsBackToLatestWhenThereIsNoHourAverage()
	{
		ItemMarket m = ItemMarket.builder(562).latestLow(83L, NOW - 60).latestHigh(89L, NOW - 60)
			.volume1h(1000, 1000).buyLimit(1000L).build();
		assertEquals(84L, (long) ItemEvaluator.buyPrice(m, Horizon.QUICK));
		assertEquals(88L, (long) ItemEvaluator.sellPrice(m, Horizon.QUICK));
	}

	@Test
	public void blockedOrF2pItemWithoutPricesIsRejectedNotThrown()
	{
		// latest prices only: Swing has no buy or sell price. Blocked and F2P-only are checked before the
		// price check, so evaluate must not unbox the missing prices (NPE seen in the dev client, 2026-11-06).
		ItemMarket m = ItemMarket.builder(562).members(true).latestLow(83L, NOW - 60).latestHigh(89L, NOW - 60)
			.volume1h(1000, 1000).buyLimit(1000L).build();
		Settings blocked = SettingsOf.of(RiskLevel.MEDIUM, Horizon.SWING, 0, false, false,
			new HashSet<>(Collections.singletonList(562)));
		assertEquals(ReasonCode.BLOCKED_ITEM, eval(m, 1_000_000, null, blocked).rejection);
		Settings f2p = SettingsOf.of(RiskLevel.MEDIUM, Horizon.SWING, 0, true, false, Collections.<Integer>emptySet());
		assertEquals(ReasonCode.MEMBERS_ITEM_F2P_ONLY, eval(m, 1_000_000, null, f2p).rejection);
	}

	@Test
	public void swingPricesIgnoreTheLatestPrices()
	{
		ItemMarket spike = item(562, 83, 89).avg1h(86L, 83L).build();
		assertEquals(85L, (long) ItemEvaluator.sellPrice(spike, Horizon.SWING));
		assertEquals(84L, (long) ItemEvaluator.buyPrice(spike, Horizon.SWING));
		ItemMarket dip = item(562, 78, 80).avg1h(86L, 83L).build();
		assertEquals(85L, (long) ItemEvaluator.sellPrice(dip, Horizon.SWING));
	}

	@Test
	public void swingPricesUseOneHourAverages()
	{
		ItemMarket m = item(1000).avg1h(1200L, 900L).build();
		assertEquals(901L, (long) ItemEvaluator.buyPrice(m, Horizon.SWING));
		assertEquals(1199L, (long) ItemEvaluator.sellPrice(m, Horizon.SWING));
		Candidate c = eval(m, 100_000, null, settings(RiskLevel.MEDIUM, Horizon.SWING));
		assertEquals(23, c.tax);
		assertEquals(275, c.netMargin);
	}

	@Test
	public void netMarginAndRoi()
	{
		Candidate c = eval(item(1000).build(), 100_000, null, medium());
		assertEquals(1001, c.buyPrice);
		assertEquals(1099, c.sellPrice);
		assertEquals(21, c.tax);
		assertEquals(77, c.netMargin);
		assertEquals(77.0 / 1001.0, c.roi, D);
	}

	@Test
	public void exemptItemKeepsFullMargin()
	{
		Candidate c = eval(item(3008).build(), 100_000, null, medium()); // energy potion
		assertEquals(0, c.tax);
		assertEquals(98, c.netMargin);
	}

	// ---- quantity caps, each binding in turn ----

	@Test
	public void cashCapBinds()
	{
		// capital = cash: 20% of 100,000 = 20,000 / 1001 = 19.98 -> 19; volume cap 100, limit 1000
		Candidate c = eval(item(1000).build(), 100_000, null, medium());
		assertEquals(19, c.quantity);
		assertTrue(c.passes());
	}

	@Test
	public void volumeCapBinds()
	{
		// 10% of 1000/h over 1 h = 100; cash and limit are looser
		Candidate c = eval(item(1000).buyLimit(null).build(), 1_000_000_000L, null, medium());
		assertEquals(100, c.quantity);
	}

	@Test
	public void swingVolumeCapLooksFourHoursAhead()
	{
		Candidate c = eval(item(1000).buyLimit(null).build(), 1_000_000_000L, null,
			settings(RiskLevel.MEDIUM, Horizon.SWING));
		assertEquals(400, c.quantity);
		assertEquals(3.2, c.cycleHours, D); // 400/250 + 400/250
		assertEquals(0.625 / 1.7, c.confidence, D); // volumeFactor = 1000 / (4 * 400); 10% spread factor 1 / 1.7
	}

	@Test
	public void volumeCapUsesThinnerSide()
	{
		Candidate c = eval(item(1000).volume1h(5000, 200).buyLimit(null).build(), 1_000_000_000L, null, medium());
		assertEquals(20, c.quantity);
	}

	@Test
	public void buyLimitCapBinds()
	{
		Candidate c = eval(item(1000).buyLimit(30L).build(), 1_000_000_000L, null, medium());
		assertEquals(30, c.quantity);
		assertTrue(c.passes());
	}

	@Test
	public void nullLimitMeansNoLimitCapButOtherCapsApply()
	{
		Candidate c = eval(item(1000).buyLimit(null).build(), 100_000, null, medium());
		assertEquals(19, c.quantity);
		assertTrue(c.passes());
	}

	@Test
	public void quantityBelowOneIsRejected()
	{
		Candidate c = eval(item(1000).build(), 1_000, null, medium()); // 200 gp share < 1001
		assertEquals(0, c.quantity);
		assertEquals(ReasonCode.QUANTITY_TOO_SMALL, c.rejection);
	}

	// ---- buy limit usage and window ----

	@Test
	public void usedUpLimitIsRejectedForBuy()
	{
		Candidate c = eval(item(1000).build(), 100_000, new BuyLimitUsage(1000, NOW - 3600), medium());
		assertEquals(ReasonCode.BUY_LIMIT_REACHED, c.rejection);
	}

	@Test
	public void overBoughtLimitCountsAsZeroLeft()
	{
		Candidate c = eval(item(1000).build(), 100_000, new BuyLimitUsage(1200, NOW - 3600), medium());
		assertEquals(ReasonCode.BUY_LIMIT_REACHED, c.rejection);
	}

	@Test
	public void partlyUsedLimitLeavesTheRest()
	{
		Candidate c = eval(item(1000).build(), 1_000_000_000L, new BuyLimitUsage(970, NOW - 60), medium());
		assertEquals(30, c.quantity);
	}

	@Test
	public void windowExpiryRestoresTheLimit()
	{
		long fourHours = 4 * 3600;
		Candidate expired = eval(item(1000).build(), 100_000, new BuyLimitUsage(1000, NOW - fourHours), medium());
		assertEquals(19, expired.quantity);
		assertTrue(expired.passes());
		Candidate stillOpen = eval(item(1000).build(), 100_000,
			new BuyLimitUsage(1000, NOW - fourHours + 1), medium());
		assertEquals(ReasonCode.BUY_LIMIT_REACHED, stillOpen.rejection);
	}

	// ---- fill time and cycle ----

	@Test
	public void fillTimesUseEachSidesVolume()
	{
		// high-price volume 2000/h (fills our sells), low-price volume 500/h (fills our buys)
		Candidate c = eval(item(1000).volume1h(2000, 500).build(), 100_000, null, medium());
		assertEquals(19, c.quantity);
		assertEquals(19 / (0.25 * 500), c.buyFillHours, D);
		assertEquals(19 / (0.25 * 2000), c.sellFillHours, D);
		assertEquals(c.buyFillHours + c.sellFillHours, c.cycleHours, D);
		assertEquals(77.0 * 19 / c.cycleHours, c.gpPerSlotHour, 1e-6);
		assertEquals(c.gpPerSlotHour * c.confidence, c.score, 1e-6);
	}

	@Test
	public void volumeCappedQuickCandidateWithEqualVolumesPassesCycle()
	{
		// volume-bound qty 100 -> 0.4 h to buy + 0.4 h to sell = 0.8 h <= 1 h
		Candidate c = eval(item(1000).buyLimit(null).build(), 1_000_000_000L, null, medium());
		assertEquals(100, c.quantity);
		assertEquals(0.8, c.cycleHours, D);
		assertNull(c.rejection);
	}

	@Test
	public void cycleLimitPerHorizon()
	{
		assertNull(ItemEvaluator.cycleRejection(1.0, Horizon.QUICK));
		assertEquals(ReasonCode.CYCLE_TOO_LONG, ItemEvaluator.cycleRejection(1.01, Horizon.QUICK));
		assertNull(ItemEvaluator.cycleRejection(8.0, Horizon.SWING));
		assertEquals(ReasonCode.CYCLE_TOO_LONG, ItemEvaluator.cycleRejection(8.01, Horizon.SWING));
		assertNull(ItemEvaluator.cycleRejection(2.0, Horizon.SWING)); // would fail Quick
	}

	// ---- confidence ----

	@Test
	public void freshnessFallsLinearlyFromFiveToTenMinutes()
	{
		ItemMarket full = item(1000).latestLow(1000L, NOW - 300).build();
		assertEquals(1.0, ItemEvaluator.freshness(full, NOW), D);
		ItemMarket half = item(1000).latestLow(1000L, NOW - 450).build();
		assertEquals(0.5, ItemEvaluator.freshness(half, NOW), D);
		ItemMarket zero = item(1000).latestHigh(1100L, NOW - 600).build();
		assertEquals(0.0, ItemEvaluator.freshness(zero, NOW), D);
		assertEquals(0.5 / 1.7, eval(half, 100_000, null, medium()).confidence, D); // 10% spread factor 1 / 1.7
	}

	@Test
	public void volumeFactorCapsAtOne()
	{
		ItemMarket m = item(1000).build();
		assertEquals(1.0 / 1.7, ItemEvaluator.confidence(m, NOW, 250), D); // volumeFactor 1; 10% spread factor 1 / 1.7
		assertEquals(0.5 / 1.7, ItemEvaluator.confidence(m, NOW, 500), D);
	}

	// ---- ranking ----

	@Test
	public void rankedByGpPerSlotHourTimesConfidence()
	{
		ItemMarket a = item(1000).build(); // 9625 gp per slot-hour at 100k cash
		ItemMarket bFresh = item(2000, 2000, 2300).build(); // 31625
		ItemMarket bStale = item(2000, 2000, 2300).latestHigh(2300L, NOW - 540).build(); // 31625 * 0.2
		Account acct = account(100_000);

		List<Candidate> r1 = SuggestionEngine.rankCandidates(market(a, bFresh), acct, medium());
		assertEquals(2, r1.size());
		assertEquals(2000, r1.get(0).itemId);
		assertEquals(1000, r1.get(1).itemId);
		assertEquals(9625.0, r1.get(1).gpPerSlotHour, 1e-6);
		assertEquals(31625.0, r1.get(0).gpPerSlotHour, 1e-6);

		List<Candidate> r2 = SuggestionEngine.rankCandidates(market(bStale, a), acct, medium());
		assertEquals(1000, r2.get(0).itemId);
		assertEquals(2000, r2.get(1).itemId);
	}

	@Test
	public void rankingLeavesOutRejectedItems()
	{
		ItemMarket good = item(1000).build();
		ItemMarket noMargin = item(3000, 1000, 1002).build();
		List<Candidate> r = SuggestionEngine.rankCandidates(market(noMargin, good), account(100_000), medium());
		assertEquals(1, r.size());
		assertEquals(1000, r.get(0).itemId);
	}

	// ---- filters ----

	@Test
	public void stalePriceIsSkipped()
	{
		assertEquals(ReasonCode.STALE_PRICE,
			eval(item(1000).latestLow(1000L, NOW - 601).build(), 100_000, null, medium()).rejection);
		assertEquals(ReasonCode.STALE_PRICE,
			eval(item(1000).latestHigh(1100L, NOW - 601).build(), 100_000, null, medium()).rejection);
		assertNull(ItemEvaluator.itemRejection(item(1000).latestLow(1000L, NOW - 600).build(), NOW, medium()));
	}

	@Test
	public void missingPricesAreSkipped()
	{
		assertEquals(ReasonCode.NO_PRICE_DATA,
			eval(item(1000).latestLow(null, 0).build(), 100_000, null, medium()).rejection);
		assertEquals(ReasonCode.NO_PRICE_DATA,
			eval(item(1000).avg1h(null, null).build(), 100_000, null,
				settings(RiskLevel.MEDIUM, Horizon.SWING)).rejection);
	}

	@Test
	public void nonPositiveMarginIsSkipped()
	{
		// buy 1001, sell 1001, tax 20 -> margin -20
		Candidate c = eval(item(1000, 1000, 1002).build(), 100_000, null, medium());
		assertEquals(-20, c.netMargin);
		assertEquals(ReasonCode.NON_POSITIVE_MARGIN, c.rejection);
	}

	@Test
	public void belowMinProfitIsSkipped()
	{
		ItemMarket m = item(1000).build(); // qty 19 * margin 77 = 1463
		Settings tooHigh = SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 1464, false, false,
			Collections.<Integer>emptySet());
		Settings justRight = SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 1463, false, false,
			Collections.<Integer>emptySet());
		assertEquals(ReasonCode.BELOW_MIN_PROFIT, eval(m, 100_000, null, tooHigh).rejection);
		assertTrue(eval(m, 100_000, null, justRight).passes());
	}

	@Test
	public void volumeMinimumPerRiskLevel()
	{
		assertEquals(ReasonCode.LOW_VOLUME,
			ItemEvaluator.itemRejection(item(1000).volume1h(49, 500).build(), NOW, settings(RiskLevel.LOW, Horizon.QUICK)));
		assertNull(ItemEvaluator.itemRejection(item(1000).volume1h(500, 50).build(), NOW, settings(RiskLevel.LOW, Horizon.QUICK)));
		assertEquals(ReasonCode.LOW_VOLUME,
			ItemEvaluator.itemRejection(item(1000).volume1h(19, 500).build(), NOW, settings(RiskLevel.MEDIUM, Horizon.QUICK)));
		assertNull(ItemEvaluator.itemRejection(item(1000).volume1h(20, 500).build(), NOW, settings(RiskLevel.MEDIUM, Horizon.QUICK)));
		assertEquals(ReasonCode.LOW_VOLUME,
			ItemEvaluator.itemRejection(item(1000).volume1h(500, 4).build(), NOW, settings(RiskLevel.HIGH, Horizon.QUICK)));
		assertNull(ItemEvaluator.itemRejection(item(1000).volume1h(500, 5).build(), NOW, settings(RiskLevel.HIGH, Horizon.QUICK)));
	}

	@Test
	public void pumpGuardSkipsThinItemsThatJumped()
	{
		// latest high 1100 vs 900 a day ago: 1100 >= 1.2 * 900 = 1080
		ItemMarket thinPumped = item(1000).volume1h(40, 40).price24hAgo(900L).build();
		assertEquals(ReasonCode.PUMP_GUARD, ItemEvaluator.itemRejection(thinPumped, NOW, medium()));
		// below the 20% line
		ItemMarket thinCalm = item(1000, 1000, 1079).volume1h(40, 40).price24hAgo(900L).build();
		assertNull(ItemEvaluator.itemRejection(thinCalm, NOW, medium()));
		// not thin (50/h)
		ItemMarket liquid = item(1000).volume1h(50, 50).price24hAgo(900L).build();
		assertNull(ItemEvaluator.itemRejection(liquid, NOW, medium()));
		// no 24h price provided
		ItemMarket unknown = item(1000).volume1h(40, 40).build();
		assertNull(ItemEvaluator.itemRejection(unknown, NOW, medium()));
	}

	@Test
	public void membersItemsAllowedUnlessF2pOnly()
	{
		ItemMarket members = item(1000).members(true).build();
		ItemMarket f2p = item(1001).members(false).build();
		Settings f2pOnly = SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 0, true, false,
			Collections.<Integer>emptySet());
		assertNull(ItemEvaluator.itemRejection(members, NOW, medium()));
		assertEquals(ReasonCode.MEMBERS_ITEM_F2P_ONLY, ItemEvaluator.itemRejection(members, NOW, f2pOnly));
		assertNull(ItemEvaluator.itemRejection(f2p, NOW, f2pOnly));
	}

	@Test
	public void blockedItemsAreSkipped()
	{
		Settings blocked = SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false,
			new HashSet<>(Collections.singleton(1000)));
		assertEquals(ReasonCode.BLOCKED_ITEM, eval(item(1000).build(), 100_000, null, blocked).rejection);
		assertTrue(eval(item(1001).build(), 100_000, null, blocked).passes());
	}

	// ---- risk levels ----

	@Test
	public void riskLevelsSizeByShareOfTotalCapital()
	{
		// cash is the whole capital here, so the share of the total is the share of the cash
		ItemMarket m = item(1000).volume1h(100_000, 100_000).buyLimit(null).build();
		long cash = 1_000_000;
		assertEquals(99, eval(m, cash, null, settings(RiskLevel.LOW, Horizon.QUICK)).quantity); // 10%
		assertEquals(199, eval(m, cash, null, settings(RiskLevel.MEDIUM, Horizon.QUICK)).quantity); // 20%
		assertEquals(349, eval(m, cash, null, settings(RiskLevel.HIGH, Horizon.QUICK)).quantity); // 35%
	}

	@Test
	public void riskLevelConstants()
	{
		assertEquals(0.10, RiskLevel.LOW.maxShare, D);
		assertEquals(0.20, RiskLevel.MEDIUM.maxShare, D);
		assertEquals(0.35, RiskLevel.HIGH.maxShare, D);
		assertEquals(0.03, RiskLevel.LOW.stopLoss, D);
		assertEquals(0.05, RiskLevel.MEDIUM.stopLoss, D);
		assertEquals(0.08, RiskLevel.HIGH.stopLoss, D);
		assertEquals(50, RiskLevel.LOW.minHourlyVolume);
		assertEquals(20, RiskLevel.MEDIUM.minHourlyVolume);
		assertEquals(5, RiskLevel.HIGH.minHourlyVolume);
	}
}
