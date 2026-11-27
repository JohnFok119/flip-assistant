package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.buyOffer;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Rule A (minimum margin %) and rule B (the per-item cap counts gp already in the item). */
public class MinMarginAndItemCapTest
{
	/** Item 1000 at Quick: buy 1001, margin 77 after tax, so roi = 7.69%; 19 units fit 100k at the 20% share. */
	private static Settings settings(long minProfit, double minMarginPercent)
	{
		return SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, minProfit, minMarginPercent, false, false,
			Collections.<Integer>emptySet(), null, null, null, Collections.<Integer>emptySet(),
			Collections.<SkipKey>emptySet());
	}

	private static Candidate eval(long exposure, Settings s)
	{
		return EngineOverloads.evaluate(item(1000).build(), NOW, 100_000, 100_000, exposure, null, s);
	}

	@Test
	public void roiBelowPercentFloorIsRejected()
	{
		assertEquals(ReasonCode.BELOW_MIN_MARGIN, eval(0, settings(0, 7.70)).rejection);
	}

	@Test
	public void roiAtOrAbovePercentFloorPasses()
	{
		assertTrue(eval(0, settings(0, 7.69)).passes());
		assertTrue(eval(0, settings(0, 1.5)).passes());
	}

	@Test
	public void zeroPercentFloorIsOff()
	{
		assertTrue(eval(0, settings(0, 0)).passes());
	}

	@Test
	public void bothFloorsAreEnforcedWhenBothSet()
	{
		// qty 19 * margin 77 = 1463 gp
		assertTrue(eval(0, settings(1463, 7.69)).passes());
		assertEquals(ReasonCode.BELOW_MIN_PROFIT, eval(0, settings(1464, 7.69)).rejection);
		assertEquals(ReasonCode.BELOW_MIN_MARGIN, eval(0, settings(1463, 7.70)).rejection);
	}

	@Test
	public void exposureReducesQuantity()
	{
		long full = eval(0, settings(0, 0)).quantity;
		Candidate c = eval(10_010, settings(0, 0));
		assertEquals(19, full);
		assertEquals(9, c.quantity);
		assertTrue(c.passes());
	}

	@Test
	public void exposureAtOrOverTheCapGivesItemCapReached()
	{
		assertEquals(ReasonCode.ITEM_CAP_REACHED, eval(20_000, settings(0, 0)).rejection);
		assertEquals(ReasonCode.ITEM_CAP_REACHED, eval(50_000, settings(0, 0)).rejection);
	}

	@Test
	public void noExposureKeepsOldBehaviour()
	{
		Candidate viaOld = EngineOverloads.evaluate(item(1000).build(), NOW, 100_000, 100_000, null, settings(0, 0));
		assertEquals(viaOld.quantity, eval(0, settings(0, 0)).quantity);
		assertEquals(19, viaOld.quantity);
	}

	@Test
	public void engineCountsHeldUnitsAtCostAndOpenBuysAsExposure()
	{
		ItemMarket m = item(1000).build();
		Settings s = settings(0, 0);
		Account heldOnly = account(100_000, Collections.<Slot>emptyList(), held(new Holding(1000, 10, 900)));
		assertEquals(9_000L, SuggestionEngine.exposure(heldOnly, m, s));
		Account unknownCost = account(100_000, Collections.<Slot>emptyList(), held(new Holding(1000, 10, 0)));
		assertEquals(10_010L, SuggestionEngine.exposure(unknownCost, m, s));
		Account open = account(100_000, slots(buyOffer(1000, 1000, 10, 4, 0.1, 1)), Collections.<Holding>emptyList());
		assertEquals(6_000L, SuggestionEngine.exposure(open, m, s));
	}

	@Test
	public void heldCapFillStopsNewBuyOfThatItem()
	{
		Settings s = settings(0, 0);
		Account full = account(100_000, Collections.<Slot>emptyList(), held(new Holding(1000, 20, 1000)));
		assertTrue(SuggestionEngine.rankCandidates(market(item(1000).build()), full, s).isEmpty());
	}
}
