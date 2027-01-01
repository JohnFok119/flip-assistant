package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static com.flipassistant.engine.EngineTestData.BUCKET_START;
import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.accountWithUsage;
import static com.flipassistant.engine.EngineTestData.buyOffer;
import static com.flipassistant.engine.EngineTestData.fillerSlots;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static com.flipassistant.engine.EngineTestData.sellOffer;
import static com.flipassistant.engine.EngineTestData.settings;
import static com.flipassistant.engine.EngineTestData.slots;
import static com.flipassistant.engine.EngineTestData.withBlocked;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SuggestionEngineTest
{
	private static final double D = 1e-9;

	private static Slot collectable(int itemId, long qty, long filled)
	{
		return EngineOverloads.offer(itemId, true, 1001, qty, filled, NOW - 100, 1, true);
	}

	private static Suggestion suggest(Market m, Account a, Settings s)
	{
		return EngineOverloads.suggest(m, a, s);
	}

	// ---- COLLECT ----

	@Test
	public void collectsACompletedOffer()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(100_000, slots(collectable(1000, 10, 10)), held()), medium());
		assertEquals(SuggestionType.COLLECT, s.type);
		assertEquals(1000, s.itemId);
		assertEquals(10, s.quantity);
		assertEquals(ReasonCode.COLLECT_READY, s.reason);
	}

	@Test
	public void doesNotCollectAPartFilledOfferThatIsStillRunning()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(100_000, slots(collectable(1000, 10, 4)), held()), medium());
		assertEquals(SuggestionType.WAIT, s.type);
	}

	@Test
	public void collectsACancelledOfferWithItemsWaiting()
	{
		// a cancelled buy: quantity is what it filled, and the engine slot is finished
		Slot cancelled = EngineOverloads.offer(1000, true, 1001, 4, 4, NOW - 100, 1, true, true);
		Suggestion s = suggest(market(item(1000).build()), account(100_000, slots(cancelled), held()), medium());
		assertEquals(SuggestionType.COLLECT, s.type);
		assertEquals(4, s.quantity);
	}

	@Test
	public void aFinishedOfferWithNothingWaitingIsNotCollected()
	{
		Slot done = EngineOverloads.offer(1000, true, 1001, 10, 10, NOW - 100, 1, false, true);
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()),
			account(0, slots(done), held()), medium()).type);
	}

	@Test
	public void partFilledOfferWithAFreshNegativeMarginIsAborted()
	{
		Suggestion s = suggest(market(item(1000, 1000, 1002).fiveMin(1000L, 1002L, BUCKET_START).build()),
			account(0, slots(EngineOverloads.offer(1000, true, 1001, 10, 4, NOW - 700, 1, true, false)), held()), medium());
		assertEquals(SuggestionType.ABORT, s.type);
		assertEquals(ReasonCode.ABORT_FAILS_FILTERS, s.reason);
	}

	@Test
	public void nothingToCollectWhenSlotsAreClean()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(0, slots(buyOffer(1000, 1001, 10, 4, 0.1, 1)), held()), medium());
		assertEquals(SuggestionType.WAIT, s.type);
	}

	// ---- SELL at latest low (stop-loss) ----

	@Test
	public void stopLossPerRiskLevel()
	{
		List<Holding> h = held(new Holding(1000, 5, 1000));
		// LOW 3%: below 970 sells
		Suggestion low = suggest(market(item(1000, 969, 1100).fiveMinLow(969L, BUCKET_START).build()), account(0, slots(), h),
			settings(RiskLevel.LOW, Horizon.QUICK));
		assertEquals(SuggestionType.SELL, low.type);
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, low.reason); // past the stop-loss, short of 3x: hold for break-even
		assertEquals(GeTax.breakevenSellPrice(1000, 1000), low.price);
		assertEquals(5, low.quantity);
		// 3x LOW = 9%: a 5m avg low of 908 (dump 909) is a deep drop; 910 is not
		Suggestion lowDeep = suggest(market(item(1000, 908, 1100).fiveMinLow(908L, BUCKET_START).build()),
			account(0, slots(), h), settings(RiskLevel.LOW, Horizon.QUICK));
		assertEquals(ReasonCode.CUT_LOSS_DEEP_DROP, lowDeep.reason);
		assertEquals(1099, lowDeep.price); // the market sell price, not the 909 dump price
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, suggest(market(item(1000, 910, 1100).fiveMinLow(910L, BUCKET_START).build()),
			account(0, slots(), h), settings(RiskLevel.LOW, Horizon.QUICK)).reason);
		// exactly 970 is not below
		assertEquals(ReasonCode.SELL_HELD, suggest(market(item(1000, 970, 1100).fiveMinLow(970L, BUCKET_START).build()), account(0, slots(), h),
			settings(RiskLevel.LOW, Horizon.QUICK)).reason);
		// MEDIUM 5%: 950 not below, 949 below
		assertEquals(ReasonCode.SELL_HELD, suggest(market(item(1000, 950, 1100).fiveMinLow(950L, BUCKET_START).build()), account(0, slots(), h),
			settings(RiskLevel.MEDIUM, Horizon.QUICK)).reason);
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, suggest(market(item(1000, 949, 1100).fiveMinLow(949L, BUCKET_START).build()), account(0, slots(), h),
			settings(RiskLevel.MEDIUM, Horizon.QUICK)).reason);
		// 3x MEDIUM = 15%: a 5m avg low of 848 is a deep drop
		assertEquals(ReasonCode.CUT_LOSS_DEEP_DROP, suggest(market(item(1000, 848, 1100).fiveMinLow(848L, BUCKET_START).build()), account(0, slots(), h),
			settings(RiskLevel.MEDIUM, Horizon.QUICK)).reason);
		// HIGH 8%: 920 not below, 919 below
		assertEquals(ReasonCode.SELL_HELD, suggest(market(item(1000, 920, 1100).fiveMinLow(920L, BUCKET_START).build()), account(0, slots(), h),
			settings(RiskLevel.HIGH, Horizon.QUICK)).reason);
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, suggest(market(item(1000, 919, 1100).fiveMinLow(919L, BUCKET_START).build()), account(0, slots(), h),
			settings(RiskLevel.HIGH, Horizon.QUICK)).reason);
		// 3x HIGH = 24%: a 5m avg low of 758 is a deep drop
		assertEquals(ReasonCode.CUT_LOSS_DEEP_DROP, suggest(market(item(1000, 758, 1100).fiveMinLow(758L, BUCKET_START).build()), account(0, slots(), h),
			settings(RiskLevel.HIGH, Horizon.QUICK)).reason);
	}

	@Test
	public void stopLossNeedsAFreeSlot()
	{
		Suggestion s = suggest(market(item(1000, 900, 1100).fiveMinLow(900L, BUCKET_START).build()),
			account(0, fillerSlots(8), held(new Holding(1000, 5, 1000))), medium());
		assertEquals(SuggestionType.WAIT, s.type);
	}

	// ---- ABORT ----

	@Test
	public void abortsABuyWhoseMarginTurnedNonPositive()
	{
		Suggestion s = suggest(market(item(1000, 1000, 1002).fiveMin(1000L, 1002L, BUCKET_START).build()),
			account(0, slots(buyOffer(1000, 1001, 10, 0, 0.2, 1)), held()), medium());
		assertEquals(SuggestionType.ABORT, s.type);
		assertEquals(1000, s.itemId);
		assertEquals(ReasonCode.ABORT_FAILS_FILTERS, s.reason);
	}

	@Test
	public void doesNotAbortABuyWithStalePrices()
	{
		ItemMarket stale = item(1000).latestLow(1000L, NOW - 7_200).latestHigh(1100L, NOW - 7_200).build();
		assertEquals(SuggestionType.WAIT, suggest(market(stale),
			account(0, slots(buyOffer(1000, 1001, 10, 0, 0.1, 1)), held()), medium()).type);
		// stale and non-positive margin is still "we don't know"
		ItemMarket staleBad = item(1000).latestLow(1000L, NOW - 7_200).latestHigh(1002L, NOW - 7_200).build();
		assertEquals(SuggestionType.WAIT, suggest(market(staleBad),
			account(0, slots(buyOffer(1000, 1001, 10, 0, 0.1, 1)), held()), medium()).type);
	}

	@Test
	public void doesNotAbortABuyWithThinVolume()
	{
		ItemMarket thin = item(1000).volume1h(1, 1).build();
		assertEquals(SuggestionType.WAIT, suggest(market(thin),
			account(0, slots(buyOffer(1000, 1001, 10, 0, 0.1, 1)), held()), medium()).type);
	}

	@Test
	public void abortsABuyOfABlockedItem()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(0, slots(buyOffer(1000, 1001, 10, 0, 0.1, 1)), held()), withBlocked(1000));
		assertEquals(SuggestionType.ABORT, s.type);
		assertEquals(ReasonCode.ABORT_FAILS_FILTERS, s.reason);
	}

	@Test
	public void doesNotAbortSellOffersOrHealthyBuys()
	{
		ItemMarket bad = item(1000, 1000, 1002).build();
		assertEquals(SuggestionType.WAIT, suggest(market(bad),
			account(0, slots(sellOffer(1000, 1100, 10, 0, 0.1, 1)), held()), medium()).type);
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()),
			account(0, slots(buyOffer(1000, 1001, 10, 0, 0.1, 1)), held()), medium()).type);
	}

	// ---- MODIFY ----

	@Test
	public void repricesABuyThatWaitedMoreThanTwiceItsExpectedFill()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(0, slots(buyOffer(1000, 990, 10, 3, 2.5, 1)), held()), medium());
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(1001, s.price);
		assertEquals(7, s.quantity);
		assertEquals(ReasonCode.OFFER_WAITING_TOO_LONG, s.reason);
	}

	@Test
	public void neverRaisesABuyOnOldAveragesOrAPumpedItem()
	{
		Account waiting = account(0, slots(buyOffer(1000, 990, 100, 3, 2.5, 1)), held());
		assertEquals(SuggestionType.MODIFY, suggest(market(item(1000).bucket1hStart(NOW - 3 * 3600).build()), waiting, medium()).type);
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).bucket1hStart(NOW - 12 * 3600).build()), waiting, medium()).type);

		assertEquals(SuggestionType.MODIFY, suggest(market(item(1000).volume1h(40, 40).price24hAgo(1_050L).build()), waiting, medium()).type);
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).volume1h(40, 40).price24hAgo(400L).build()), waiting, medium()).type);
		// also when it trades less than the minimum volume, which is checked before the pump guard
		assertEquals(SuggestionType.MODIFY, suggest(market(item(1000).volume1h(15, 15).price24hAgo(1_050L).build()), waiting, medium()).type);
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).volume1h(15, 15).price24hAgo(400L).build()), waiting, medium()).type);
		// a sell is still re-priced
		Account selling = account(0, slots(sellOffer(1000, 1200, 10, 0, 3, 1)), held());
		assertEquals(SuggestionType.MODIFY, suggest(market(item(1000).bucket1hStart(NOW - 12 * 3600).build()), selling, medium()).type);
	}

	@Test
	public void repricesASellToTheSuggestedSellPrice()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(0, slots(sellOffer(1000, 1200, 10, 0, 3, 1)), held()), medium());
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(1099, s.price);
	}

	@Test
	public void sellRepriceIsFlooredAtBreakEven()
	{
		// suggested sell is 84, but break-even on an 84 buy is 86
		ItemMarket chaos = item(562, 82, 85).avg1h(85L, 82L).build();
		Suggestion s = suggest(market(chaos),
			account(0, slots(sellOffer(562, 90, 10, 0, 3, 1).withAvgBuyPrice(84L)), held()), medium());
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(86, s.price);
	}

	@Test
	public void sellAlreadyAtBreakEvenIsNotRepriced()
	{
		ItemMarket chaos = item(562, 82, 85).avg1h(85L, 82L).build();
		Suggestion s = suggest(market(chaos),
			account(0, slots(sellOffer(562, 86, 10, 0, 3, 1).withAvgBuyPrice(84L)), held()), medium());
		assertEquals(SuggestionType.WAIT, s.type);
	}

	@Test
	public void sellRepriceCutsAtTheMarketSellPriceWhenTheStopLossApplies()
	{
		// the 5m avg low 82 is more than 15% (3x the 5% stop-loss) under an avg buy of 100: cut at 84, the market sell price (85 - 1)
		ItemMarket chaos = item(562, 82, 85).avg1h(85L, 82L).fiveMinLow(82L, BUCKET_START).build();
		Suggestion s = suggest(market(chaos),
			account(0, slots(sellOffer(562, 120, 10, 0, 3, 1).withAvgBuyPrice(100L)), held()), medium());
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(84, s.price);
	}

	@Test
	public void sellRepriceHoldsAtBreakEvenWhileTheDropIsShallow()
	{
		// 82 is 8.9% under an avg buy of 90: past the stop-loss, short of 3x. A listing at break-even is kept.
		ItemMarket chaos = item(562, 82, 85).avg1h(85L, 82L).fiveMinLow(82L, BUCKET_START).build();
		long breakEven = GeTax.breakevenSellPrice(90, 562);
		assertEquals(SuggestionType.WAIT, suggest(market(chaos),
			account(0, slots(sellOffer(562, breakEven, 10, 0, 3, 1).withAvgBuyPrice(90L)), held()), medium()).type);
		// a listing below break-even is raised to it, never cut
		Suggestion s = suggest(market(chaos),
			account(0, slots(sellOffer(562, 85, 10, 0, 3, 1).withAvgBuyPrice(90L)), held()), medium());
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(breakEven, s.price);
	}

	@Test
	public void sellRepriceWithUnknownAvgBuyKeepsTheSuggestedPrice()
	{
		ItemMarket chaos = item(562, 82, 85).avg1h(85L, 82L).build();
		Suggestion s = suggest(market(chaos),
			account(0, slots(sellOffer(562, 90, 10, 0, 3, 1)), held()), medium());
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(84, s.price);
	}

	@Test
	public void doesNotRepriceUntilTheMultipleIsExceeded()
	{
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()),
			account(0, slots(buyOffer(1000, 990, 10, 0, 1.9, 1)), held()), medium()).type);
		// the wait must reach the multiple: exactly 2.0 x expected counts
		assertEquals(SuggestionType.MODIFY, suggest(market(item(1000).build()),
			account(0, slots(buyOffer(1000, 990, 10, 0, 2.0, 1)), held()), medium()).type);
	}

	/** A running sell; lastFillAgoSec -1 means no fill seen yet. */
	private static Slot fillingSell(long price, long qty, long filled, long placedAgoSec, double expectedHours,
		long lastFillAgoSec)
	{
		return EngineOverloads.offer(1000, false, price, qty, filled, NOW - placedAgoSec, expectedHours, false, false,
			lastFillAgoSec < 0 ? 0 : NOW - lastFillAgoSec);
	}

	@Test
	public void doesNotRepriceAnOfferThatIsStillFilling()
	{
		// the live plank case: 27 planks sold at 117, expected fill ~8 s, 148 s since placing, last fill 42 s ago
		ItemMarket planks = item(960, 110, 117).build();
		Slot filling = EngineOverloads.offer(960, false, 117, 27, 11, NOW - 148, 8.0 / 3600, false, false, NOW - 42);
		assertEquals(SuggestionType.WAIT, suggest(market(planks), account(0, slots(filling), held()), medium()).type);
	}

	@Test
	public void doesNotRepriceBeforeTheMinimumWaitEvenWhenPastTwiceTheExpectedFill()
	{
		// waited 4 min, expected 8 s: 2 x expected is long past, the 5 min Quick floor is not
		Slot s = EngineOverloads.offer(1000, false, 1200, 10, 0, NOW - 240, 8.0 / 3600, false, false);
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()), account(0, slots(s), held()), medium()).type);
	}

	@Test
	public void repricesAnOfferWithNoRecentFillPastTheMinimumWaitAndTwiceExpected()
	{
		// 6 min waited, last fill 6 min ago, expected 8 s
		Suggestion s = suggest(market(item(1000).build()),
			account(0, slots(fillingSell(1200, 10, 3, 360, 8.0 / 3600, 360)), held()), medium());
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(1099, s.price);
		assertEquals(7, s.quantity);
	}

	@Test
	public void aRecentFillBlocksRepricingEvenPastTheMinimumWait()
	{
		// 10 min waited but the last fill was 2 min ago
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()),
			account(0, slots(fillingSell(1200, 10, 3, 600, 8.0 / 3600, 120)), held()), medium()).type);
	}

	@Test
	public void neverLowersASellThatFilledWithinTheWindow()
	{
		// own price 1099 equals the suggested sell price and it filled 1 min ago: leave it alone
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()),
			account(0, slots(fillingSell(1099, 10, 3, 3_600, 0.001, 60)), held()), medium()).type);
		// a higher sell that filled 1 min ago is not undercut either
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()),
			account(0, slots(fillingSell(1200, 10, 3, 3_600, 0.001, 60)), held()), medium()).type);
	}

	@Test
	public void minimumWaitFloorHoldsForQuick()
	{
		Settings quick = settings(RiskLevel.MEDIUM, Horizon.QUICK);
		Market m = market(item(1000).build());
		assertEquals(SuggestionType.WAIT, suggest(m, account(0, slots(fillingSell(1200, 10, 0, 299, 0.001, -1)), held()),
			quick).type);
		assertEquals(SuggestionType.MODIFY, suggest(m, account(0, slots(fillingSell(1200, 10, 0, 300, 0.001, -1)), held()),
			quick).type);
	}

	@Test
	public void minimumWaitFloorHoldsForSwing()
	{
		Settings swing = settings(RiskLevel.MEDIUM, Horizon.SWING);
		Market m = market(item(1000).build());
		// 29 min 59 s is under the 30 min Swing floor; 5 min would have passed the Quick floor
		assertEquals(SuggestionType.WAIT, suggest(m, account(0, slots(fillingSell(1200, 10, 0, 1_799, 0.001, -1)), held()),
			swing).type);
		assertEquals(SuggestionType.MODIFY, suggest(m, account(0, slots(fillingSell(1200, 10, 0, 1_800, 0.001, -1)), held()),
			swing).type);
	}

	// ---- SELL a held item ----

	@Test
	public void sellsAHeldItemAtItsSuggestedSellPrice()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(0, slots(), held(new Holding(1000, 5, 900))), medium());
		assertEquals(SuggestionType.SELL, s.type);
		assertEquals(ReasonCode.SELL_HELD, s.reason);
		assertEquals(1099, s.price);
		assertEquals(5, s.quantity);
		assertEquals((1099 - 21 - 900) * 5L, s.expectedProfit);
	}

	@Test
	public void holdsWhenNoSlotIsFreeToSell()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(0, fillerSlots(8), held(new Holding(1000, 5, 900))), medium());
		assertEquals(SuggestionType.WAIT, s.type);
	}

	@Test
	public void sellBeatsBuy()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(100_000, slots(), held(new Holding(1000, 5, 900))), medium());
		assertEquals(SuggestionType.SELL, s.type);
	}

	// ---- spike-proof prices and break-even sells ----

	@Test
	public void chaosRuneSpikeIsNotBought()
	{
		// latest high 89 was a spike over the 1h average 86: sell 85, buy 84, tax 1 -> margin 0
		ItemMarket chaos = item(562, 83, 89).avg1h(86L, 83L).build();
		assertEquals(SuggestionType.WAIT, suggest(market(chaos), account(1_000_000), medium()).type);
	}

	@Test
	public void heldItemIsNotSoldBelowBreakEven()
	{
		// suggested sell is 84, but 84 - 1 tax = 83 loses money on an 84 buy: break-even is 86
		ItemMarket chaos = item(562, 82, 85).avg1h(85L, 82L).build();
		Suggestion s = suggest(market(chaos), account(0, slots(), held(new Holding(562, 2_282, 84))), medium());
		assertEquals(SuggestionType.SELL, s.type);
		assertEquals(ReasonCode.SELL_HELD, s.reason);
		assertEquals(86, s.price);
		assertEquals((86 - GeTax.tax(86, 562) - 84) * 2_282L, s.expectedProfit);
		assertTrue(s.expectedProfit >= 0);
	}

	@Test
	public void heldItemAboveBreakEvenSellsAtTheSuggestedPrice()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(0, slots(), held(new Holding(1000, 5, 900))), medium());
		assertEquals(1099, s.price);
	}

	@Test
	public void stopLossStillSellsBelowBreakEven()
	{
		// both sides of the market fell under the 1000 paid
		Suggestion s = suggest(market(item(1000, 840, 900).fiveMinLow(840L, BUCKET_START).build()),
			account(0, slots(), held(new Holding(1000, 5, 1000))), medium());
		assertEquals(ReasonCode.CUT_LOSS_DEEP_DROP, s.reason);
		assertEquals(899, s.price);
		assertTrue(s.expectedProfit < 0);
	}

	// ---- BUY ----

	@Test
	public void buysTheTopCandidate()
	{
		Suggestion s = suggest(market(item(1000).build(), item(2000, 2000, 2300).build()), account(100_000), medium());
		assertEquals(SuggestionType.BUY, s.type);
		assertEquals(2000, s.itemId);
		assertEquals(2001, s.price);
		assertEquals(9, s.quantity);
		assertEquals(Horizon.QUICK, s.horizon);
		assertEquals(253L * 9, s.expectedProfit);
		assertEquals(0.072, s.expectedCycleHours, D);
		assertEquals(1.0 / 2.2, s.confidence, D); // 15% spread factor 1 / 2.2
		assertEquals(ReasonCode.BEST_CANDIDATE, s.reason);
	}

	@Test
	public void swingBuyUsesAveragePrices()
	{
		ItemMarket m = item(1000).avg1h(1200L, 900L).build();
		Suggestion s = suggest(market(m), account(100_000), settings(RiskLevel.MEDIUM, Horizon.SWING));
		assertEquals(SuggestionType.BUY, s.type);
		assertEquals(901, s.price);
		assertEquals(Horizon.SWING, s.horizon);
	}

	@Test
	public void sellOnlyNeverBuys()
	{
		Settings sellOnly = SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, true,
			Collections.<Integer>emptySet());
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()), account(100_000), sellOnly).type);
	}

	@Test
	public void sellOnlyStillSells()
	{
		Settings sellOnly = SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, true,
			Collections.<Integer>emptySet());
		assertEquals(SuggestionType.SELL, suggest(market(item(1000).build()),
			account(100_000, slots(), held(new Holding(1000, 5, 900))), sellOnly).type);
	}

	@Test
	public void reservedSlotsAreNotUsedForBuying()
	{
		Market m = market(item(1000).build());
		// 7 of 8 slots busy: one free
		assertEquals(SuggestionType.WAIT, suggest(m, account(100_000, fillerSlots(7), held(), 1), medium()).type);
		assertEquals(SuggestionType.BUY, suggest(m, account(100_000, fillerSlots(7), held(), 0), medium()).type);
		// 6 busy: two free, one reserved leaves one
		assertEquals(SuggestionType.BUY, suggest(m, account(100_000, fillerSlots(6), held(), 1), medium()).type);
		// all 8 busy
		assertEquals(SuggestionType.WAIT, suggest(m, account(100_000, fillerSlots(8), held(), 0), medium()).type);
	}

	@Test
	public void reservedSlotsDoNotBlockSelling()
	{
		Suggestion s = suggest(market(item(1000).build()),
			account(0, fillerSlots(7), held(new Holding(1000, 5, 900)), 1), medium());
		assertEquals(SuggestionType.SELL, s.type);
	}

	@Test
	public void usedUpBuyLimitMeansNoBuy()
	{
		Account a = accountWithUsage(100_000, 1000, new BuyLimitUsage(1000, NOW - 60));
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()), a, medium()).type);
		// another item is still suggested
		Suggestion s = suggest(market(item(1000).build(), item(2000).build()), a, medium());
		assertEquals(SuggestionType.BUY, s.type);
		assertEquals(2000, s.itemId);
	}

	@Test
	public void itemWithAnActiveOfferIsNotABuyCandidate()
	{
		Market m = market(item(1000).build(), item(2000).build());
		Suggestion withBuy = suggest(m, account(100_000, slots(buyOffer(1000, 1001, 10, 0, 0.1, 1)), held()), medium());
		assertEquals(SuggestionType.BUY, withBuy.type);
		assertEquals(2000, withBuy.itemId);
		Suggestion withSell = suggest(m, account(100_000, slots(sellOffer(1000, 1099, 10, 0, 0.1, 1)), held()), medium());
		assertEquals(SuggestionType.BUY, withSell.type);
		assertEquals(2000, withSell.itemId);
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()),
			account(100_000, slots(buyOffer(1000, 1001, 10, 0, 0.1, 1)), held()), medium()).type);
	}

	@Test
	public void expiredWindowAllowsBuyAgain()
	{
		Account a = accountWithUsage(100_000, 1000, new BuyLimitUsage(1000, NOW - 4 * 3600));
		assertEquals(SuggestionType.BUY, suggest(market(item(1000).build()), a, medium()).type);
	}

	@Test
	public void waitsWhenCashDoesNotAllowOneUnit()
	{
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()), account(1_000), medium()).type);
	}

	@Test
	public void waitsWhenNoCandidatePasses()
	{
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000, 1000, 1002).build()), account(100_000), medium()).type);
		assertEquals(SuggestionType.WAIT, suggest(market(), account(100_000), medium()).type);
		assertEquals(SuggestionType.WAIT, suggest(market(item(1000).build()), account(100_000), withBlocked(1000)).type);
	}

	// ---- fill open slots before collecting ----

	private static Slot finishedSell(int itemId)
	{
		return EngineOverloads.offer(itemId, false, 1099, 10, 10, NOW - 100, 1, true, true);
	}

	private static Account accountWithUncollectedGp(long inventoryGp, long uncollectedGp, List<Slot> slots)
	{
		return new Account(inventoryGp + uncollectedGp, slots, held(), new java.util.HashMap<Integer, BuyLimitUsage>(),
			0, 8, uncollectedGp);
	}

	@Test
	public void aFreeSlotIsFilledWithABuyBeforeCollecting()
	{
		Suggestion s = suggest(market(item(1000).build(), item(2000).build()),
			account(100_000, slots(collectable(1000, 10, 10)), held()), medium());
		assertEquals(SuggestionType.BUY, s.type);
		assertEquals(2000, s.itemId);
	}

	@Test
	public void aFreeSlotIsFilledWithASellBeforeCollecting()
	{
		Suggestion s = suggest(market(item(1000).build(), item(2000).build()),
			account(100_000, slots(collectable(1000, 10, 10)), held(new Holding(2000, 5, 900))), medium());
		assertEquals(SuggestionType.SELL, s.type);
		assertEquals(2000, s.itemId);
		assertEquals(ReasonCode.SELL_HELD, s.reason);
	}

	@Test
	public void noFreeSlotCollectsFirstToFreeOneForASell()
	{
		List<Slot> full = fillerSlots(7);
		full.add(finishedSell(1000));
		Suggestion s = suggest(market(item(1000).build(), item(2000).build()),
			account(100_000, full, held(new Holding(2000, 5, 900))), medium());
		assertEquals(SuggestionType.COLLECT, s.type);
		assertEquals(ReasonCode.COLLECT_FREE_SLOT, s.reason);
	}

	@Test
	public void noFreeSlotCollectsFirstToFreeOneForABuy()
	{
		List<Slot> full = fillerSlots(7);
		full.add(finishedSell(1000));
		Suggestion s = suggest(market(item(1000).build(), item(2000).build()), account(100_000, full, held()), medium());
		assertEquals(SuggestionType.COLLECT, s.type);
		assertEquals(ReasonCode.COLLECT_FREE_SLOT, s.reason);
	}

	@Test
	public void noFreeSlotAndNothingToPlaceIsAPlainCollect()
	{
		List<Slot> full = fillerSlots(7);
		full.add(finishedSell(1000));
		Suggestion s = suggest(market(item(1000).build()), account(100_000, full, held()), medium());
		assertEquals(SuggestionType.COLLECT, s.type);
		assertEquals(ReasonCode.COLLECT_READY, s.reason);
	}

	@Test
	public void collectsFirstWhenTheItemsToSellAreStillUncollected()
	{
		// the bought units sit in a finished buy slot: they cannot be sold until collected
		Suggestion s = suggest(market(item(1000).build()),
			account(0, slots(collectable(1000, 10, 10)), held(new Holding(1000, 10, 900))), medium());
		assertEquals(SuggestionType.COLLECT, s.type);
		assertEquals(ReasonCode.COLLECT_FOR_SELL, s.reason);
		assertEquals(1000, s.itemId);
	}

	@Test
	public void collectsFirstWhenTheBuyNeedsGpWaitingUncollected()
	{
		Suggestion s = suggest(market(item(2000).build()),
			accountWithUncollectedGp(4_000, 95_832, slots(finishedSell(1000))), medium());
		assertEquals(SuggestionType.COLLECT, s.type);
		assertEquals(ReasonCode.COLLECT_FOR_FUNDS, s.reason);
		assertEquals(95_832, s.collectGp);
	}

	@Test
	public void buysWithoutCollectingWhenTheInventoryGpCoversIt()
	{
		Suggestion s = suggest(market(item(2000).build()),
			accountWithUncollectedGp(100_000, 1_000, slots(finishedSell(1000))), medium());
		assertEquals(SuggestionType.BUY, s.type);
	}

	// ---- priority order ----

	@Test
	public void decisionsFollowTheFixedPriorityOrder()
	{
		ItemMarket good = item(1000).build();
		ItemMarket stopLossItem = item(2000, 960, 1060).fiveMinLow(960L, BUCKET_START).build();
		ItemMarket abortItem = item(3000, 1000, 1002).fiveMin(1000L, 1002L, BUCKET_START).build();
		Market m = market(good, stopLossItem, abortItem);
		Settings s = medium();

		Slot collect = collectable(4000, 10, 10);
		Slot abort = buyOffer(3000, 1001, 10, 0, 0.2, 1);
		Slot modify = buyOffer(1000, 990, 10, 0, 3, 1);
		Holding stop = new Holding(2000, 5, 1100);
		Holding sell = new Holding(1000, 5, 900);

		Suggestion stopLoss = suggest(m, account(100_000, slots(collect, abort, modify), held(stop, sell)), s);
		assertEquals(SuggestionType.SELL, stopLoss.type);
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, stopLoss.reason);
		assertEquals(GeTax.breakevenSellPrice(1100, 2000), stopLoss.price);

		assertEquals(SuggestionType.ABORT, suggest(m, account(100_000, slots(collect, abort, modify), held(sell)), s).type);

		assertEquals(SuggestionType.MODIFY, suggest(m, account(100_000, slots(collect, modify), held(sell)), s).type);

		Suggestion sellHeld = suggest(m, account(100_000, slots(collect), held(sell)), s);
		assertEquals(SuggestionType.SELL, sellHeld.type);
		assertEquals(ReasonCode.SELL_HELD, sellHeld.reason);

		assertEquals(SuggestionType.BUY, suggest(m, account(100_000, slots(collect), held()), s).type);

		Settings sellOnly = SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, true,
			Collections.<Integer>emptySet());
		Suggestion collected = suggest(m, account(100_000, slots(collect), held()), sellOnly);
		assertEquals(SuggestionType.COLLECT, collected.type);
		assertEquals(ReasonCode.COLLECT_READY, collected.reason);

		assertEquals(SuggestionType.WAIT, suggest(m, account(100_000, slots(), held()), sellOnly).type);
	}
}
