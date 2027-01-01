package com.flipassistant.engine;

import static com.flipassistant.engine.EngineTestData.NOW;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import org.junit.Test;

public class GuardsEngineTest
{
	private static final long CASH = 1_000_000L;

	/** Settings with G1 and G2 set to the given modes, everything else default. */
	private static Settings settings(GuardMode g1, GuardMode g2)
	{
		GuardModes modes = GuardModes.defaults().with(GuardModes.Guard.G1, g1).with(GuardModes.Guard.G2, g2);
		Settings base = EngineTestData.medium();
		return new Settings(base.risk, base.horizon, 0, 0.0, false, false, Collections.<Integer>emptySet(), null, null,
			null, Collections.<Integer>emptySet(), Collections.<SkipKey>emptySet(), modes,
			Collections.<Integer>emptySet(), false);
	}

	/** Default item: net margin 77 on buy 1001, about 7.7%. */
	private static ItemMarket wide(double noise)
	{
		return EngineTestData.item(1).history(new ItemHistory(noise, 0.0, 100, 100, 100L)).build();
	}

	/** Buy 1001, sell 1030: tax 20, net margin 9, about 0.9%. */
	private static ItemMarket thin(Double noise)
	{
		ItemMarket.Builder b = EngineTestData.item(1, 1000, 1030);
		if (noise != null)
		{
			b.history(new ItemHistory(noise, 0.0, 100, 100, 100L));
		}
		return b.build();
	}

	private static Candidate eval(ItemMarket m, Settings s)
	{
		return EngineOverloads.evaluate(m, NOW, CASH, null, s);
	}

	@Test
	public void g1OnBlocksNoisyCandidate()
	{
		Candidate c = eval(thin(5.0), settings(GuardMode.ON, GuardMode.OFF));
		assertEquals(ReasonCode.GUARD_SAFETY_BUFFER, c.rejection);
	}

	@Test
	public void g1ShadowDoesNotBlock()
	{
		Candidate c = eval(thin(5.0), settings(GuardMode.SHADOW, GuardMode.OFF));
		assertNotEquals(ReasonCode.GUARD_SAFETY_BUFFER, c.rejection);
	}

	@Test
	public void g1OnWithoutHistoryDoesNotBlock()
	{
		Candidate c = eval(thin(null), settings(GuardMode.ON, GuardMode.OFF));
		assertNotEquals(ReasonCode.GUARD_SAFETY_BUFFER, c.rejection);
	}

	@Test
	public void g1OnPassesWhenMarginClearsNoise()
	{
		Candidate c = eval(wide(1.0), settings(GuardMode.ON, GuardMode.OFF));
		assertNotEquals(ReasonCode.GUARD_SAFETY_BUFFER, c.rejection);
	}

	private static Settings settingsG3G4(GuardMode g3, GuardMode g4)
	{
		GuardModes modes = GuardModes.defaults().with(GuardModes.Guard.G1, GuardMode.OFF)
			.with(GuardModes.Guard.G2, GuardMode.OFF).with(GuardModes.Guard.G3, g3).with(GuardModes.Guard.G4, g4);
		Settings base = EngineTestData.medium();
		return new Settings(base.risk, base.horizon, 0, 0.0, false, false, Collections.<Integer>emptySet(), null, null,
			null, Collections.<Integer>emptySet(), Collections.<SkipKey>emptySet(), modes,
			Collections.<Integer>emptySet(), false);
	}

	private static ItemMarket withTrend(Double trend)
	{
		ItemMarket.Builder b = EngineTestData.item(1);
		if (trend != null)
		{
			b.history(new ItemHistory(0.0, trend, 100, 100, 100L));
		}
		return b.build();
	}

	/** Default item buys at 1001; high alch 1200, nature rune 100 and rising 5%: floor 1100 x 1.03 > 1001. */
	private static Candidate evalAlch(Integer highAlch, GuardMode g4)
	{
		ItemMarket m = EngineTestData.item(1).highAlch(highAlch).build();
		ItemMarket nature = EngineTestData.item(EngineDefaults.NATURE_RUNE_ITEM_ID)
			.history(new ItemHistory(0.0, 5.0, 100, 100, 100L)).build();
		return EngineOverloads.evaluate(m, NOW, CASH, CASH, 0L, null, settingsG3G4(GuardMode.OFF, g4), nature);
	}

	@Test
	public void g3OnBlocksFallingItem()
	{
		assertEquals(ReasonCode.GUARD_TREND_DOWN, eval(withTrend(-9.0), settingsG3G4(GuardMode.ON, GuardMode.OFF)).rejection);
	}

	@Test
	public void g3ShadowDoesNotBlock()
	{
		assertNotEquals(ReasonCode.GUARD_TREND_DOWN,
			eval(withTrend(-9.0), settingsG3G4(GuardMode.SHADOW, GuardMode.OFF)).rejection);
	}

	@Test
	public void g3OnWithoutHistoryDoesNotBlock()
	{
		assertNotEquals(ReasonCode.GUARD_TREND_DOWN,
			eval(withTrend(null), settingsG3G4(GuardMode.ON, GuardMode.OFF)).rejection);
	}

	@Test
	public void g4OnBlocksOnTheFloorWhileNatureRises()
	{
		assertEquals(ReasonCode.GUARD_ALCH_FLOOR, evalAlch(1200, GuardMode.ON).rejection);
	}

	@Test
	public void g4ShadowDoesNotBlock()
	{
		assertNotEquals(ReasonCode.GUARD_ALCH_FLOOR, evalAlch(1200, GuardMode.SHADOW).rejection);
	}

	@Test
	public void g4OnWithoutHighAlchDoesNotBlock()
	{
		assertNotEquals(ReasonCode.GUARD_ALCH_FLOOR, evalAlch(null, GuardMode.ON).rejection);
	}

	@Test
	public void g2OnShrinksQuantityByFactor()
	{
		ItemMarket m = thin(null);
		Candidate full = eval(m, settings(GuardMode.OFF, GuardMode.OFF));
		Candidate shrunk = eval(m, settings(GuardMode.OFF, GuardMode.ON));
		double factor = Guards.g2SizeByMargin(full.roi * 100.0).factor;
		assertTrue(factor < 1.0);
		assertTrue(full.quantity > 4);
		assertEquals((long) Math.floor(full.quantity * factor + 1e-9), shrunk.quantity);
		assertTrue(shrunk.quantity < full.quantity);
	}

	@Test
	public void g2ShadowLeavesQuantityUnchanged()
	{
		ItemMarket m = thin(null);
		Candidate full = eval(m, settings(GuardMode.OFF, GuardMode.OFF));
		Candidate shadow = eval(m, settings(GuardMode.OFF, GuardMode.SHADOW));
		assertEquals(full.quantity, shadow.quantity);
	}

	// ---- G5 and G6

	private static Settings settingsG5G6(GuardMode g5, GuardMode g6)
	{
		GuardModes modes = GuardModes.defaults().with(GuardModes.Guard.G1, GuardMode.OFF)
			.with(GuardModes.Guard.G2, GuardMode.OFF).with(GuardModes.Guard.G5, g5).with(GuardModes.Guard.G6, g6);
		Settings base = EngineTestData.medium();
		return new Settings(base.risk, base.horizon, 0, 0.0, false, false, Collections.<Integer>emptySet(), null, null,
			null, Collections.<Integer>emptySet(), Collections.<SkipKey>emptySet(), modes,
			Collections.<Integer>emptySet(), false);
	}

	private static Suggestion repriceSell(long low, Slot offer, GuardMode g5)
	{
		return EngineOverloads.suggest(EngineTestData.market(
			EngineTestData.item(1000, low, 1100).fiveMinLow(low, EngineTestData.BUCKET_START).build()),
			EngineTestData.account(0, EngineTestData.slots(offer), EngineTestData.held()),
			settingsG5G6(g5, GuardMode.OFF));
	}

	private static final long RECENT = NOW - 5_000;
	private static final long OLD = NOW - EngineDefaults.HOLD_RECOVERY_SECONDS - 60;

	/** Step 3 never re-prices a sell below cost unless it is an exit (the break-even floor), so test the seam. */
	@Test
	public void g5SeamBlocksABelowCostNonExemptRepriceOnlyWhenOn()
	{
		long avg = 1000;
		long below = GeTax.breakevenSellPrice(avg, 1000) - 1;
		ReasonCode why = ReasonCode.OFFER_WAITING_TOO_LONG;
		assertTrue(SuggestionEngine.g5Blocks(settingsG5G6(GuardMode.ON, GuardMode.OFF), below, avg, 1000, null, why));
		assertFalse(SuggestionEngine.g5Blocks(settingsG5G6(GuardMode.SHADOW, GuardMode.OFF), below, avg, 1000, null, why));
		assertFalse(SuggestionEngine.g5Blocks(settingsG5G6(GuardMode.OFF, GuardMode.OFF), below, avg, 1000, null, why));
		assertFalse(SuggestionEngine.g5Blocks(settingsG5G6(GuardMode.ON, GuardMode.OFF), below, null, 1000, null, why));
		assertFalse(SuggestionEngine.g5Blocks(settingsG5G6(GuardMode.ON, GuardMode.OFF), below, avg, 1000,
			ReasonCode.CUT_LOSS_DEEP_DROP, why));
		assertFalse(SuggestionEngine.g5Blocks(settingsG5G6(GuardMode.ON, GuardMode.OFF),
			GeTax.breakevenSellPrice(avg, 1000), avg, 1000, null, why));
	}

	@Test
	public void g5OnStillCutsALossOnADeepDrop()
	{
		Slot slot = EngineTestData.sellOffer(1000, 1022, 5, 0, 3, 1).withAvgBuyPrice(1000L).withLastBuyFillSec(RECENT);
		Suggestion s = repriceSell(840, slot, GuardMode.ON);
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(1099, s.price); // the market sell price, not the 841 dump price
		assertEquals(ReasonCode.CUT_LOSS_DEEP_DROP, s.exitReason);
	}

	@Test
	public void g5OnStillCutsALossWhenTheWindowIsOver()
	{
		Slot slot = EngineTestData.sellOffer(1000, 1022, 5, 0, 3, 1).withAvgBuyPrice(1000L).withLastBuyFillSec(OLD);
		Suggestion s = repriceSell(900, slot, GuardMode.ON);
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(1099, s.price); // the market sell price, not the 901 dump price
		assertEquals(ReasonCode.CUT_LOSS_WINDOW_OVER, s.exitReason);
	}

	@Test
	public void g5OnStillRepricesUpToBreakEvenWhileHolding()
	{
		Slot slot = EngineTestData.sellOffer(1000, 950, 5, 0, 3, 1).withAvgBuyPrice(1000L).withLastBuyFillSec(RECENT);
		Suggestion s = repriceSell(900, slot, GuardMode.ON);
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(GeTax.breakevenSellPrice(1000, 1000), s.price);
		assertNull(s.exitReason);
	}

	private static Suggestion buySuggestion(Long guide, GuardMode g6)
	{
		ItemMarket m = EngineTestData.item(1).guidePrice(guide).build();
		return EngineOverloads.suggest(EngineTestData.market(m), EngineTestData.account(CASH),
			settingsG5G6(GuardMode.OFF, g6));
	}

	@Test
	public void g6OnWarnsAndLeavesPriceAndQuantityAlone()
	{
		Suggestion plain = buySuggestion(null, GuardMode.OFF);
		assertEquals(SuggestionType.BUY, plain.type);
		Suggestion s = buySuggestion(944L, GuardMode.ON); // 1001 / 944 = 6% above
		assertEquals(SuggestionType.BUY, s.type);
		assertEquals("Buy price is 6% above the GE guide price", s.warning);
		assertEquals(plain.price, s.price);
		assertEquals(plain.quantity, s.quantity);
	}

	@Test
	public void g6ShadowAndUnknownGuideGiveNoWarning()
	{
		assertNull(buySuggestion(944L, GuardMode.SHADOW).warning);
		assertNull(buySuggestion(null, GuardMode.ON).warning);
		assertNull(buySuggestion(1000L, GuardMode.ON).warning);
		assertNull(buySuggestion(0L, GuardMode.ON).warning);
	}
}
