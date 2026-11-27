package com.flipassistant.engine;

import org.junit.Test;

import static com.flipassistant.engine.EngineTestData.BUCKET_START;
import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static com.flipassistant.engine.EngineTestData.settings;
import static com.flipassistant.engine.EngineTestData.slots;
import static com.flipassistant.engine.EngineTestData.withBlocked;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

/**
 * A buy is cancelled for a lost margin only when the 5m average confirms it and the offer has rested (10 min
 * Quick, 1 h Swing), unless the confirmed break is big. The Quick sell price ignores one low print the 5m
 * average does not confirm.
 */
public class AbortConfirmationTest
{
	private static final int YEW = 66;

	/** Yew longbow (u): latest 139 high / 140 low (crossed), 1h avg 154 / 143, 5m avg 153 / 141. */
	private static ItemMarket.Builder yew()
	{
		return ItemMarket.builder(YEW)
			.latestHigh(139L, NOW - 60)
			.latestLow(140L, NOW - 60)
			.avg1h(154L, 143L)
			.volume1h(60_000, 60_000)
			.buyLimit(5000L)
			.fiveMin(141L, 153L, BUCKET_START);
	}

	/** A market where the latest and 5m prices leave no margin at all (buy 1001, sell 1001). */
	private static ItemMarket.Builder noMargin()
	{
		return item(1000, 1000, 1002).fiveMin(1000L, 1002L, BUCKET_START);
	}

	private static Slot buyPlaced(int itemId, long price, long secondsAgo)
	{
		return EngineOverloads.offer(itemId, true, price, 100, 0, NOW - secondsAgo, 1, false);
	}

	private static Suggestion suggest(ItemMarket m, Slot slot, Settings s)
	{
		return EngineOverloads.suggest(market(m), account(0, slots(slot), held()), s);
	}

	@Test
	public void yewCaseIsNotAbortedAt41SecondsNorAt15Minutes()
	{
		Slot at41s = EngineOverloads.offer(YEW, true, 144, 4160, 361, NOW - 41, 1, false);
		assertNotEquals(SuggestionType.ABORT, suggest(yew().build(), at41s, medium()).type);
		Slot at15min = EngineOverloads.offer(YEW, true, 144, 4160, 361, NOW - 900, 1, false);
		assertNotEquals(SuggestionType.ABORT, suggest(yew().build(), at15min, medium()).type);
	}

	@Test
	public void confirmedNoMarginButOnlyThreeMinutesRestedUnderQuickIsNotAborted()
	{
		assertNotEquals(SuggestionType.ABORT, suggest(noMargin().build(), buyPlaced(1000, 1001, 180), medium()).type);
	}

	@Test
	public void confirmedNoMarginAfterElevenMinutesUnderQuickIsAborted()
	{
		Suggestion s = suggest(noMargin().build(), buyPlaced(1000, 1001, 660), medium());
		assertEquals(SuggestionType.ABORT, s.type);
		assertEquals(ReasonCode.ABORT_FAILS_FILTERS, s.reason);
	}

	@Test
	public void swingNeedsAFullHourOfRest()
	{
		Settings swing = settings(RiskLevel.MEDIUM, Horizon.SWING);
		ItemMarket m = item(1000, 1000, 1002).avg1h(1002L, 1000L).fiveMin(1000L, 1002L, BUCKET_START).build();
		assertNotEquals(SuggestionType.ABORT, suggest(m, buyPlaced(1000, 1001, 660), swing).type);
		assertNotEquals(SuggestionType.ABORT, suggest(m, buyPlaced(1000, 1001, 3599), swing).type);
		assertEquals(SuggestionType.ABORT, suggest(m, buyPlaced(1000, 1001, 3600), swing).type);
	}

	@Test
	public void bigConfirmedBreakAbortsAfterOneMinute()
	{
		// 5m sell after tax is 981, far below 90% of an offer price of 1200
		assertEquals(SuggestionType.ABORT, suggest(noMargin().build(), buyPlaced(1000, 1200, 60), medium()).type);
		// offer price 1050: 981 is only about 6.6% under it, less than 2 x 5%
		assertNotEquals(SuggestionType.ABORT, suggest(noMargin().build(), buyPlaced(1000, 1050, 60), medium()).type);
	}

	@Test
	public void missingOrStaleFiveMinuteBucketNeverAbortsOnMargin()
	{
		ItemMarket missing = item(1000, 1000, 1002).build();
		assertNotEquals(SuggestionType.ABORT, suggest(missing, buyPlaced(1000, 1200, 7200), medium()).type);
		ItemMarket stale = item(1000, 1000, 1002).fiveMin(1000L, 1002L, NOW - 1000).build();
		assertNotEquals(SuggestionType.ABORT, suggest(stale, buyPlaced(1000, 1200, 7200), medium()).type);
		ItemMarket oneSide = item(1000, 1000, 1002).fiveMin(1000L, null, BUCKET_START).build();
		assertNotEquals(SuggestionType.ABORT, suggest(oneSide, buyPlaced(1000, 1200, 7200), medium()).type);
	}

	@Test
	public void blockedItemIsStillAbortedImmediately()
	{
		Suggestion s = EngineOverloads.suggest(market(item(1000).build()),
			account(0, slots(buyPlaced(1000, 1001, 5)), held()), withBlocked(1000));
		assertEquals(SuggestionType.ABORT, s.type);
	}

	// ---- confirmed Quick sell price

	@Test
	public void quickSellIgnoresOneLowPrintTheFiveMinuteAverageDoesNotConfirm()
	{
		assertEquals(Long.valueOf(152), ItemEvaluator.sellPrice(yew().build(), Horizon.QUICK));
	}

	@Test
	public void quickSellStillCappedByTheHourlyAverageOnASpikeUp()
	{
		ItemMarket m = yew().latestHigh(170L, NOW - 60).build();
		assertEquals(Long.valueOf(153), ItemEvaluator.sellPrice(m, Horizon.QUICK));
	}

	@Test
	public void quickSellWithoutAFiveMinuteBucketKeepsMinOfLatestAndHourly()
	{
		ItemMarket low = yew().fiveMin(null, null, 0).build();
		assertEquals(Long.valueOf(138), ItemEvaluator.sellPrice(low, Horizon.QUICK));
		ItemMarket spike = yew().fiveMin(null, null, 0).latestHigh(170L, NOW - 60).build();
		assertEquals(Long.valueOf(153), ItemEvaluator.sellPrice(spike, Horizon.QUICK));
	}

	@Test
	public void thinItemSellPriceIsUnchangedByTheFiveMinuteAverage()
	{
		ItemMarket thin = yew().volume1h(40, 40).build();
		assertEquals(Long.valueOf(153), ItemEvaluator.sellPrice(thin, Horizon.QUICK));
	}

	@Test
	public void sellHeldAfterTheCancelSuggestsTheConfirmedPriceNotTheBreakEvenFloor()
	{
		Account a = account(0, slots(), held(new Holding(YEW, 361, 139)));
		Suggestion s = EngineOverloads.suggest(market(yew().build()), a, medium());
		assertEquals(SuggestionType.SELL, s.type);
		assertEquals(ReasonCode.SELL_HELD, s.reason);
		assertEquals(152, s.price);
	}

	@Test
	public void fiveMinFreshChecksAgeAndPresence()
	{
		assertEquals(true, ItemEvaluator.fiveMinFresh(yew().build(), NOW));
		assertEquals(false, ItemEvaluator.fiveMinFresh(yew().fiveMin(141L, 153L, NOW - 901).build(), NOW));
		assertEquals(false, ItemEvaluator.fiveMinFresh(yew().fiveMin(null, null, 0).build(), NOW));
	}
}
