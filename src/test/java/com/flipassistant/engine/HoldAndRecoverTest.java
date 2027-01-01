package com.flipassistant.engine;

import org.junit.Test;

import static com.flipassistant.engine.EngineTestData.BUCKET_START;
import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static com.flipassistant.engine.EngineTestData.sellOffer;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Held units worth less than paid: list at break-even, wait out the window, cut only on a deep drop or when it ends. */
public class HoldAndRecoverTest
{
	private static final long FIRST_FILL_RECENT = NOW - 3_600;
	private static final long FIRST_FILL_OLD = NOW - EngineDefaults.HOLD_RECOVERY_SECONDS - 60;

	private static Holding holding(long firstFill)
	{
		return new Holding(1000, 5, 1000, firstFill - 0, firstFill);
	}

	/** Dump price (5m avg low + 1) of low + 1; medium stop-loss 5%, deep cut at 15%. */
	private static Suggestion run(long low, Holding h)
	{
		return EngineOverloads.suggest(market(item(1000, low, 1100).fiveMinLow(low, BUCKET_START).build()),
			account(0, slots(), held(h)), medium());
	}

	/** As {@link #run}, with a sell listing in a slot and nothing held. */
	private static Suggestion runSlot(long low, Slot offer)
	{
		return EngineOverloads.suggest(market(item(1000, low, 1100).fiveMinLow(low, BUCKET_START).build()),
			account(0, slots(offer), held()), medium());
	}

	// ---- break-even price maths

	@Test
	public void breakEvenCoversTheBuyCostAfterTax()
	{
		for (long buy : new long[] {1, 49, 50, 51, 100, 1000, 12_345, 1_000_000, 300_000_000L})
		{
			long p = GeTax.breakevenSellPrice(buy, 1000);
			assertTrue("net at " + p, p - GeTax.tax(p, 1000) >= buy);
			assertTrue("one gp lower must not cover it, buy " + buy, p - 1 - GeTax.tax(p - 1, 1000) < buy + 1);
		}
	}

	@Test
	public void breakEvenOfATaxFreeItemIsBuyPlusOne()
	{
		assertEquals(1001, GeTax.breakevenSellPrice(1000, 13190)); // old school bond, exempt
		assertEquals(11, GeTax.breakevenSellPrice(10, 1000)); // under 50 gp, no tax
	}

	@Test
	public void breakEvenOfABigItemUsesTheTaxCap()
	{
		long p = GeTax.breakevenSellPrice(400_000_000L, 1000);
		assertEquals(400_000_001L + GeTax.MAX_TAX, p);
	}

	// ---- the rules

	@Test
	public void shallowDropInsideTheWindowListsAtBreakEven()
	{
		Suggestion s = run(900, holding(FIRST_FILL_RECENT)); // 10% down: past the 5% stop-loss, short of 15%
		assertEquals(SuggestionType.SELL, s.type);
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, s.reason);
		assertEquals(GeTax.breakevenSellPrice(1000, 1000), s.price);
	}

	@Test
	public void deepDropCutsTheLossAtTheMarketSellPrice()
	{
		Suggestion s = run(840, holding(FIRST_FILL_RECENT)); // 16% down
		assertEquals(ReasonCode.CUT_LOSS_DEEP_DROP, s.reason);
		assertEquals(1099, s.price); // not the 841 dump price
	}

	@Test
	public void exactlyThreeTimesTheStopLossIsNotYetDeep()
	{
		// 850 is exactly 15% under: dump price 851 is not below the line
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, run(849, holding(FIRST_FILL_RECENT)).reason);
		assertEquals(ReasonCode.CUT_LOSS_DEEP_DROP, run(848, holding(FIRST_FILL_RECENT)).reason);
	}

	@Test
	public void shallowDropAfterTheWindowCutsTheLoss()
	{
		Suggestion s = run(900, holding(FIRST_FILL_OLD));
		assertEquals(ReasonCode.CUT_LOSS_WINDOW_OVER, s.reason);
		assertEquals(1099, s.price); // not the 901 dump price
	}

	@Test
	public void unknownFirstFillStartsTheWindowAtTheLastBuyFill()
	{
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, run(900, new Holding(1000, 5, 1000, NOW - 5_000)).reason);
		assertEquals(ReasonCode.CUT_LOSS_WINDOW_OVER, run(900, new Holding(1000, 5, 1000, FIRST_FILL_OLD)).reason);
	}

	@Test
	public void unknownFirstAndLastFillMeansTheWindowIsNotOver()
	{
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, run(900, new Holding(1000, 5, 1000, 0)).reason);
	}

	@Test
	public void sellListingWithUnknownFirstFillIsCutOnceTheLastBuyFillIsPastTheWindow()
	{
		long breakEven = GeTax.breakevenSellPrice(1000, 1000);
		Slot recent = sellOffer(1000, breakEven, 5, 0, 3, 1).withAvgBuyPrice(1000L).withLastBuyFillSec(NOW - 5_000);
		assertEquals(SuggestionType.WAIT, runSlot(900, recent).type);
		Slot old = sellOffer(1000, breakEven, 5, 0, 3, 1).withAvgBuyPrice(1000L).withLastBuyFillSec(FIRST_FILL_OLD);
		Suggestion s = runSlot(900, old);
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(1099, s.price); // not the 901 dump price
	}

	@Test
	public void marketBackAboveBreakEvenSellsNormally()
	{
		// the dump price is back at the buy: no stop-loss applies, the ordinary sell logic runs
		Suggestion s = run(1000, holding(FIRST_FILL_RECENT));
		assertEquals(ReasonCode.SELL_HELD, s.reason);
	}

	@Test
	public void missingDumpPriceFallsThrough()
	{
		ItemMarket noLow = ItemMarket.builder(1000).latestHigh(1100L, NOW - 60).avg1h(1100L, 1000L)
			.volume1h(1000, 1000).buyLimit(1000L).build();
		Suggestion s = EngineOverloads.suggest(market(noLow),
			account(0, slots(), held(holding(FIRST_FILL_RECENT))), medium());
		assertTrue(s.reason != ReasonCode.HOLD_FOR_BREAK_EVEN);
	}
}
