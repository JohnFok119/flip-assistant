package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The history gate in rankCandidates, and the defaults of the new Settings fields. */
public class RequireHistoryTest
{
	private static Market threeItems()
	{
		return market(
			item(1, 1000, 1100).build(),
			item(2, 1000, 1200).build(),
			item(3, 1000, 1300).build());
	}

	private static Settings gated(boolean require, Set<Integer> ready)
	{
		Settings m = medium();
		return new Settings(m.risk, m.horizon, m.minProfit, m.minMarginPercent, m.f2pOnly, m.sellOnly,
			m.blockedItemIds, null, null, null, m.skippedItemIds, m.skippedKeys, GuardModes.defaults(), ready, require);
	}

	@Test
	public void gateHoldsBackAnItemWithoutHistoryAndLetsTheNextThrough()
	{
		Market m = threeItems();
		int best = SuggestionEngine.rankCandidates(m, account(10_000_000), medium()).get(0).itemId;
		Set<Integer> ready = new HashSet<>(Set.of(1, 2, 3));
		ready.remove(best);
		List<Candidate> gatedList = SuggestionEngine.rankCandidates(m, account(10_000_000), gated(true, ready));
		assertEquals(2, gatedList.size());
		for (Candidate c : gatedList)
		{
			assertFalse(c.itemId == best);
		}
		Suggestion s = EngineOverloads.suggest(m, account(10_000_000), gated(true, ready));
		assertEquals(SuggestionType.BUY, s.type);
		assertFalse(s.itemId == best);
	}

	@Test
	public void gateOffChangesNothing()
	{
		Market m = threeItems();
		List<Candidate> plain = SuggestionEngine.rankCandidates(m, account(10_000_000), medium());
		List<Candidate> off = SuggestionEngine.rankCandidates(m, account(10_000_000),
			gated(false, Collections.<Integer>emptySet()));
		assertEquals(plain.size(), off.size());
		for (int i = 0; i < plain.size(); i++)
		{
			assertEquals(plain.get(i).itemId, off.get(i).itemId);
		}
	}

	@Test
	public void gateWithNothingReadyHoldsEverythingBack()
	{
		assertTrue(SuggestionEngine.rankCandidates(threeItems(), account(10_000_000),
			gated(true, Collections.<Integer>emptySet())).isEmpty());
	}

	@Test
	public void existingConstructorsUseTheReviewDefaultsAndNoGate()
	{
		Settings s = medium();
		assertFalse(s.requireHistory);
		assertTrue(s.historyReadyIds.isEmpty());
		for (GuardModes.Guard g : GuardModes.Guard.values())
		{
			assertEquals(g.defaultMode, s.guardModes.get(g));
		}
		Settings small = SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false, Collections.<Integer>emptySet());
		assertFalse(small.requireHistory);
		assertEquals(GuardModes.defaults().asMap(), small.guardModes.asMap());
	}

	@Test
	public void guardModesDefaultsAndAnyActive()
	{
		GuardModes d = GuardModes.defaults();
		assertEquals(7, GuardModes.Guard.values().length);
		assertTrue(d.anyActive());
		GuardModes allOff = d;
		for (GuardModes.Guard g : GuardModes.Guard.values())
		{
			allOff = allOff.with(g, GuardMode.OFF);
		}
		assertFalse(allOff.anyActive());
		assertTrue(allOff.with(GuardModes.Guard.G4, GuardMode.ON).anyActive());
		// the original is immutable
		assertEquals(GuardMode.OFF, d.get(GuardModes.Guard.G4));
	}

	@Test
	public void reviewDefaultsTurnOnOnlyG5AndG6AndNeedNoHistory()
	{
		GuardModes d = GuardModes.defaults();
		for (GuardModes.Guard g : GuardModes.Guard.values())
		{
			boolean on = g == GuardModes.Guard.G5 || g == GuardModes.Guard.G6;
			assertEquals(g.name(), on ? GuardMode.ON : GuardMode.OFF, d.get(g));
		}
		// G5 and G6 read no price history, so nothing is downloaded and no BUY waits for it
		assertFalse(d.needsHistory());
		assertTrue(d.with(GuardModes.Guard.G1, GuardMode.SHADOW).needsHistory());
		assertTrue(d.with(GuardModes.Guard.G3, GuardMode.ON).needsHistory());
		assertTrue(d.with(GuardModes.Guard.G4, GuardMode.SHADOW).needsHistory());
		assertFalse(d.with(GuardModes.Guard.G2, GuardMode.ON).with(GuardModes.Guard.G7, GuardMode.ON).needsHistory());
	}
}
