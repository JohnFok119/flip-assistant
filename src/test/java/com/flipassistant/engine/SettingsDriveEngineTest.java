package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.fillerSlots;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.slots;
import static com.flipassistant.engine.EngineOverloads.suggest;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Each test changes exactly one setting and shows the engine output change. */
public class SettingsDriveEngineTest
{
	private static final Set<Integer> NONE = Collections.<Integer>emptySet();

	private static Settings settings(RiskLevel risk, Horizon h, long minProfit, boolean f2p, boolean sellOnly,
		Set<Integer> blocked, Double maxShare, Double stopLoss, Long minVol, Set<Integer> skipped)
	{
		return SettingsOf.of(risk, h, minProfit, f2p, sellOnly, blocked, maxShare, stopLoss, minVol, skipped);
	}

	private static Settings mediumWith(Double maxShare, Double stopLoss, Long minVol)
	{
		return settings(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false, NONE, maxShare, stopLoss, minVol, NONE);
	}

	private static Set<Integer> ids(int... v)
	{
		Set<Integer> s = new HashSet<>();
		for (int i : v)
		{
			s.add(i);
		}
		return s;
	}

	/** Item 2000 has the bigger margin, so it outranks item 1000. */
	private static Market twoItems(boolean bestIsF2p)
	{
		return market(item(1000).members(false).build(), item(2000, 2000, 2400).members(!bestIsF2p).build());
	}

	@Test
	public void timeframeHorizonChangesPriceAndQuantity()
	{
		Market m = market(item(1000).avg1h(1200L, 900L).build());
		Suggestion quick = suggest(m, account(10_000_000), EngineTestData.settings(RiskLevel.MEDIUM, Horizon.QUICK));
		Suggestion swing = suggest(m, account(10_000_000), EngineTestData.settings(RiskLevel.MEDIUM, Horizon.SWING));
		assertEquals(SuggestionType.BUY, quick.type);
		assertEquals(SuggestionType.BUY, swing.type);
		assertEquals(1001, quick.price);
		assertEquals(901, swing.price);
		assertEquals(100, quick.quantity);
		assertEquals(400, swing.quantity);
	}

	@Test
	public void riskLevelChangesQuantity()
	{
		Market m = market(item(1000).build());
		Suggestion low = suggest(m, account(100_000), EngineTestData.settings(RiskLevel.LOW, Horizon.QUICK));
		Suggestion high = suggest(m, account(100_000), EngineTestData.settings(RiskLevel.HIGH, Horizon.QUICK));
		assertEquals(9, low.quantity);
		assertEquals(34, high.quantity);
	}

	@Test
	public void riskLevelChangesBuyToWaitOnThinVolume()
	{
		Market m = market(item(1000).volume1h(30, 30).build());
		assertEquals(SuggestionType.WAIT,
			suggest(m, account(100_000), EngineTestData.settings(RiskLevel.LOW, Horizon.QUICK)).type);
		assertEquals(SuggestionType.BUY,
			suggest(m, account(100_000), EngineTestData.settings(RiskLevel.MEDIUM, Horizon.QUICK)).type);
	}

	@Test
	public void maxShareOverrideChangesQuantity()
	{
		Market m = market(item(1000).build());
		Suggestion def = suggest(m, account(100_000), mediumWith(null, null, null));
		Suggestion over = suggest(m, account(100_000), mediumWith(0.5, null, null));
		assertEquals(19, def.quantity);
		assertEquals(49, over.quantity);
	}

	@Test
	public void stopLossOverrideChangesSellReason()
	{
		// bought at 1050, latest low 1000: down 4.76%, inside the 5% medium default
		Market m = market(item(1000).fiveMinLow(1000L, EngineTestData.BUCKET_START).build());
		Suggestion def = suggest(m, account(0, slots(), held(new Holding(1000, 5, 1050))), mediumWith(null, null, null));
		Suggestion tight = suggest(m, account(0, slots(), held(new Holding(1000, 5, 1050))), mediumWith(null, 0.04, null));
		assertEquals(SuggestionType.SELL, def.type);
		assertEquals(ReasonCode.SELL_HELD, def.reason);
		assertEquals(1099, def.price);
		assertEquals(SuggestionType.SELL, tight.type);
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, tight.reason);
		assertEquals(GeTax.breakevenSellPrice(1050, 1000), tight.price);
	}

	@Test
	public void minVolumeOverrideChangesBuyToWait()
	{
		Market m = market(item(1000).volume1h(30, 30).build());
		assertEquals(SuggestionType.BUY, suggest(m, account(100_000), mediumWith(null, null, null)).type);
		assertEquals(SuggestionType.WAIT, suggest(m, account(100_000), mediumWith(null, null, 40L)).type);
	}

	@Test
	public void minVolumeOverrideCanLoosenTheRiskDefault()
	{
		Market m = market(item(1000).volume1h(30, 30).build());
		Settings lowRisk = EngineTestData.settings(RiskLevel.LOW, Horizon.QUICK);
		Settings lowRiskLoose = settings(RiskLevel.LOW, Horizon.QUICK, 0, false, false, NONE, null, null, 10L, NONE);
		assertEquals(SuggestionType.WAIT, suggest(m, account(100_000), lowRisk).type);
		assertEquals(SuggestionType.BUY, suggest(m, account(100_000), lowRiskLoose).type);
	}

	@Test
	public void nullOverridesFallBackToTheRiskDefaults()
	{
		for (RiskLevel r : RiskLevel.values())
		{
			Settings s = settings(r, Horizon.QUICK, 0, false, false, NONE, null, null, null, NONE);
			assertEquals(r.maxShare, s.maxShare, 0.0);
			assertEquals(r.stopLoss, s.stopLoss, 0.0);
			assertEquals(r.minHourlyVolume, s.minHourlyVolume);
		}
		Market m = market(item(1000).build());
		Suggestion viaNull = suggest(m, account(100_000), mediumWith(null, null, null));
		Suggestion viaDefault = suggest(m, account(100_000), EngineTestData.medium());
		assertEquals(viaDefault.quantity, viaNull.quantity);
		assertEquals(viaDefault.price, viaNull.price);
	}

	@Test
	public void reservedSlotsChangeBuyToWait()
	{
		Market m = market(item(1000).build());
		assertEquals(SuggestionType.BUY,
			suggest(m, account(100_000, fillerSlots(7), held(), 0), EngineTestData.medium()).type);
		assertEquals(SuggestionType.WAIT,
			suggest(m, account(100_000, fillerSlots(7), held(), 1), EngineTestData.medium()).type);
	}

	@Test
	public void minProfitChangesBuyToWait()
	{
		// 19 units x 77 gp = 1463 gp
		Market m = market(item(1000).build());
		Settings ok = settings(RiskLevel.MEDIUM, Horizon.QUICK, 1463, false, false, NONE, null, null, null, NONE);
		Settings tooHigh = settings(RiskLevel.MEDIUM, Horizon.QUICK, 1464, false, false, NONE, null, null, null, NONE);
		assertEquals(SuggestionType.BUY, suggest(m, account(100_000), ok).type);
		assertEquals(SuggestionType.WAIT, suggest(m, account(100_000), tooHigh).type);
	}

	@Test
	public void sellOnlyChangesBuyToWait()
	{
		Market m = market(item(1000).build());
		Settings sellOnly = settings(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, true, NONE, null, null, null, NONE);
		assertEquals(SuggestionType.BUY, suggest(m, account(100_000), EngineTestData.medium()).type);
		assertEquals(SuggestionType.WAIT, suggest(m, account(100_000), sellOnly).type);
	}

	@Test
	public void f2pOnlyChangesTheChosenItem()
	{
		// best item (2000) is members-only; the F2P item (1000) is second
		Market m = twoItems(false);
		Settings f2p = settings(RiskLevel.MEDIUM, Horizon.QUICK, 0, true, false, NONE, null, null, null, NONE);
		assertEquals(2000, suggest(m, account(100_000), EngineTestData.medium()).itemId);
		assertEquals(1000, suggest(m, account(100_000), f2p).itemId);
	}

	@Test
	public void blockedItemsChangeTheChosenItem()
	{
		Market m = twoItems(true);
		assertEquals(2000, suggest(m, account(100_000), EngineTestData.medium()).itemId);
		assertEquals(1000, suggest(m, account(100_000), EngineTestData.withBlocked(2000)).itemId);
	}

	@Test
	public void skippedItemChangesTheChosenItem()
	{
		Market m = twoItems(true);
		Settings skip = settings(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false, NONE, null, null, null, ids(2000));
		assertEquals(2000, suggest(m, account(100_000), EngineTestData.medium()).itemId);
		Suggestion next = suggest(m, account(100_000), skip);
		assertEquals(SuggestionType.BUY, next.type);
		assertEquals(1000, next.itemId);
	}

	@Test
	public void skippingTheOnlyCandidateWaits()
	{
		Market m = market(item(1000).build());
		Settings skip = settings(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false, NONE, null, null, null, ids(1000));
		assertEquals(SuggestionType.WAIT, suggest(m, account(100_000), skip).type);
	}

	@Test
	public void skipOnlyAffectsBuyNotSellingAHeldItem()
	{
		Market m = market(item(1000).build());
		Settings skip = settings(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false, NONE, null, null, null, ids(1000));
		assertEquals(SuggestionType.SELL,
			suggest(m, account(0, slots(), held(new Holding(1000, 5, 900))), skip).type);
	}

	@Test
	public void skipListHoldsAnItemForFifteenMinutes()
	{
		SkipList list = new SkipList();
		list.skip(2000, EngineTestData.NOW);
		assertTrue(list.active(EngineTestData.NOW + 1).contains(2000));
		assertTrue(list.active(EngineTestData.NOW + EngineDefaults.SKIP_COOLDOWN_SECONDS - 1).contains(2000));
		assertFalse(list.active(EngineTestData.NOW + EngineDefaults.SKIP_COOLDOWN_SECONDS).contains(2000));
		assertEquals(900, EngineDefaults.SKIP_COOLDOWN_SECONDS);
	}

	@Test
	public void expiredSkipLetsTheItemBackIn()
	{
		Market m = twoItems(true);
		SkipList list = new SkipList();
		list.skip(2000, EngineTestData.NOW);
		Settings during = settings(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false, NONE, null, null, null,
			list.active(EngineTestData.NOW + 899));
		Settings after = settings(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false, NONE, null, null, null,
			list.active(EngineTestData.NOW + 900));
		assertEquals(1000, suggest(m, account(100_000), during).itemId);
		assertEquals(2000, suggest(m, account(100_000), after).itemId);
	}
}
