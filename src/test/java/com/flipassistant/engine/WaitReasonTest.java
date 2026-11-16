package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;

import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.fillerSlots;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;

/** The reason code of a WAIT says why nothing is suggested. */
public class WaitReasonTest
{
	@Test
	public void allSlotsBusyWithAGoodBuyAvailableSaysNoFreeSlot()
	{
		Suggestion s = SuggestionEngine.suggest(market(item(1000).build()),
			account(100_000, fillerSlots(8), held()), medium());
		assertEquals(SuggestionType.WAIT, s.type);
		assertEquals(ReasonCode.WAIT_NO_FREE_SLOT, s.reason);
	}

	@Test
	public void sellOnlyWithNothingToSellSaysSellOnly()
	{
		Settings sellOnly = new Settings(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, true, Collections.<Integer>emptySet());
		Suggestion s = SuggestionEngine.suggest(market(item(1000).build()),
			account(100_000, slots(), held()), sellOnly);
		assertEquals(ReasonCode.WAIT_SELL_ONLY, s.reason);
	}

	@Test
	public void noCandidateThatPassesTheFiltersSaysNothingWorthFlipping()
	{
		Suggestion s = SuggestionEngine.suggest(market(), account(100_000, slots(), held()), medium());
		assertEquals(SuggestionType.WAIT, s.type);
		assertEquals(ReasonCode.NOTHING_TO_DO, s.reason);
	}
}
