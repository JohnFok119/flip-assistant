package com.flipassistant.engine;

import org.junit.Test;

import java.util.Arrays;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.sellOffer;
import static com.flipassistant.engine.EngineTestData.settings;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * A stop-loss needs a price print newer than the last buy fill, confirmed by a completed 5m bucket that started
 * after the fill, and waits out a grace period unless the drop is twice the stop-loss.
 * Medium stop-loss is 5%: bought at 1000, the threshold is 950 (a 2x drop is 900).
 */
public class StopLossConfirmationTest
{
	private static final long BUY = 1000;
	/** Quick grace is 900 s. */
	private static final long OUTSIDE_GRACE_FILL = NOW - 1000;
	private static final long INSIDE_GRACE_FILL = NOW - 600;
	/** A completed 5m bucket that started after both fills above. */
	private static final long BUCKET = NOW - 400;

	private static ItemMarket.Builder falling(long latestLow, long latestLowTime)
	{
		return ItemMarket.builder(1000)
			.latestLow(latestLow, latestLowTime)
			.latestHigh(1100L, NOW - 60)
			.avg1h(1100L, 1000L)
			.volume1h(1000, 1000)
			.buyLimit(1000L);
	}

	private static Suggestion run(ItemMarket m, long lastBuyFillSec, Horizon h)
	{
		return SuggestionEngine.suggest(market(m),
			account(0, slots(), held(new Holding(1000, 5, BUY, lastBuyFillSec))), settings(RiskLevel.MEDIUM, h));
	}

	// ---- the live Echo virtus ornament kit case (item 30443, HIGH risk)

	// the brief's ts "9777" / "9968" are the last four digits of 1793239777 / 1793239968, just before 1793240085
	private static final long KIT_HIGH_TIME = 1_793_239_777L;
	private static final long KIT_LOW_TIME = 1_793_239_968L;

	private static ItemMarket.Builder kit()
	{
		return ItemMarket.builder(30443)
			.latestHigh(705_000L, KIT_HIGH_TIME)
			.latestLow(575_000L, KIT_LOW_TIME)
			.avg1h(683_802L, 627_127L)
			.volume1h(17, 12)
			.buyLimit(8L);
	}

	@Test
	public void kitCaseNoStopLossAt0155BecauseTheLowPrintIsOlderThanTheBuyFill()
	{
		long fill = 1_793_240_146L;
		long now = 1_793_240_155L;
		// even a 5m bucket is present, but it started before the fill
		ItemMarket m = kit().fiveMinLow(575_000L, 1_793_239_800L).build();
		Account a = account(0, slots(), held(new Holding(30443, 1, 662_773, fill)));
		Suggestion s = SuggestionEngine.suggest(new Market(now, Arrays.asList(m)), a,
			settings(RiskLevel.HIGH, Horizon.QUICK));
		assertNotEquals(ReasonCode.STOP_LOSS, s.reason);
		assertNull(ItemEvaluator.stopLossPrice(m, 662_773, fill, now, settings(RiskLevel.HIGH, Horizon.QUICK)));
	}

	@Test
	public void kitCaseNoBuyAt0085BecauseOfTheSpike()
	{
		long now = 1_793_240_085L;
		ItemMarket m = kit().build();
		Settings high = settings(RiskLevel.HIGH, Horizon.QUICK);
		// priced from the hourly averages (627,128 / 683,801), but latest low is 8.3% under its average
		assertEquals(Long.valueOf(627_128L), ItemEvaluator.buyPrice(m, Horizon.QUICK));
		assertEquals(Long.valueOf(683_801L), ItemEvaluator.sellPrice(m, Horizon.QUICK));
		assertEquals(ReasonCode.THIN_PRICE_SPIKE, ItemEvaluator.itemRejection(m, now, high));
		Market market = new Market(now, Arrays.asList(m));
		Account a = account(100_000_000);
		assertEquals(0, SuggestionEngine.rankCandidates(market, a, high).size());
		assertNotEquals(SuggestionType.BUY, SuggestionEngine.suggest(market, a, high).type);
	}

	// ---- confirmed drops

	@Test
	public void confirmedDropAfterTheGraceSellsAtTheFiveMinuteAvgLowPlusOne()
	{
		ItemMarket m = falling(900, NOW - 60).fiveMinLow(920L, BUCKET).build();
		Suggestion s = run(m, OUTSIDE_GRACE_FILL, Horizon.QUICK);
		assertEquals(SuggestionType.SELL, s.type);
		// 8% down is past the 5% stop-loss but short of 3x (15%): hold for break-even, do not dump
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, s.reason);
		assertEquals(GeTax.breakevenSellPrice(BUY, 1000), s.price);
	}

	@Test
	public void aLowPrintOlderThanTheFillDoesNotFire()
	{
		ItemMarket m = falling(900, OUTSIDE_GRACE_FILL - 5).fiveMinLow(920L, BUCKET).build();
		assertEquals(ReasonCode.SELL_HELD, run(m, OUTSIDE_GRACE_FILL, Horizon.QUICK).reason);
	}

	@Test
	public void aFiveMinuteBucketThatStartedBeforeTheFillDoesNotConfirm()
	{
		ItemMarket m = falling(900, NOW - 60).fiveMinLow(920L, OUTSIDE_GRACE_FILL - 100).build();
		assertEquals(ReasonCode.SELL_HELD, run(m, OUTSIDE_GRACE_FILL, Horizon.QUICK).reason);
	}

	@Test
	public void aSingleLowPrintWithoutAFiveMinuteBucketDoesNotFire()
	{
		ItemMarket m = falling(900, NOW - 60).build();
		assertEquals(ReasonCode.SELL_HELD, run(m, OUTSIDE_GRACE_FILL, Horizon.QUICK).reason);
	}

	@Test
	public void aBucketAboveTheThresholdDoesNotConfirmADippingPrint()
	{
		ItemMarket m = falling(900, NOW - 60).fiveMinLow(980L, BUCKET).build();
		assertEquals(ReasonCode.SELL_HELD, run(m, OUTSIDE_GRACE_FILL, Horizon.QUICK).reason);
	}

	// ---- grace period

	@Test
	public void insideTheGraceAOneTimesDropDoesNotFire()
	{
		// 7% below the buy: past the 5% stop-loss, short of 2x (10%)
		ItemMarket m = falling(930, NOW - 60).fiveMinLow(930L, BUCKET).build();
		assertEquals(ReasonCode.SELL_HELD, run(m, INSIDE_GRACE_FILL, Horizon.QUICK).reason);
	}

	@Test
	public void insideTheGraceAConfirmedTwoTimesDropFires()
	{
		ItemMarket m = falling(890, NOW - 60).fiveMinLow(890L, BUCKET).build();
		Suggestion s = run(m, INSIDE_GRACE_FILL, Horizon.QUICK);
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, s.reason);
		assertEquals(GeTax.breakevenSellPrice(BUY, 1000), s.price);
	}

	@Test
	public void swingGraceIsAnHour()
	{
		// 1000 s after the fill: past Quick's grace, inside Swing's
		ItemMarket m = falling(930, NOW - 60).fiveMinLow(930L, BUCKET).build();
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, run(m, OUTSIDE_GRACE_FILL, Horizon.QUICK).reason);
		assertEquals(ReasonCode.SELL_HELD, run(m, OUTSIDE_GRACE_FILL, Horizon.SWING).reason);
	}

	// ---- unknown fill time

	@Test
	public void unknownFillTimeNeedsTheFiveMinuteConfirmation()
	{
		ItemMarket noBucket = falling(930, NOW - 60).build();
		assertEquals(ReasonCode.SELL_HELD, run(noBucket, 0L, Horizon.QUICK).reason);
	}

	@Test
	public void unknownFillTimeWithAConfirmedDropFiresAtOnceWithNoGrace()
	{
		ItemMarket m = falling(930, NOW - 60).fiveMinLow(930L, BUCKET).build();
		Suggestion s = run(m, 0L, Horizon.QUICK);
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, s.reason);
		assertEquals(GeTax.breakevenSellPrice(BUY, 1000), s.price);
	}

	// ---- a sell offer being re-priced uses the same rule

	@Test
	public void sellRepriceDoesNotCutToAPreFillPrint()
	{
		ItemMarket chaos = item(562, 82, 85).avg1h(85L, 82L).fiveMinLow(82L, BUCKET).build();
		// the units were bought after the 82 print: no stop-loss, so the price stays at or above break-even
		Slot offer = sellOffer(562, 90, 10, 0, 3, 1).withAvgBuyPrice(90L).withLastBuyFillSec(NOW - 30);
		Suggestion s = SuggestionEngine.suggest(market(chaos), account(0, slots(offer), held()),
			settings(RiskLevel.MEDIUM, Horizon.QUICK));
		assertEquals(SuggestionType.MODIFY, s.type);
		assertTrue(s.price > 90);
	}
}
