package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.BUCKET_START;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.buyOffer;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static com.flipassistant.engine.EngineTestData.sellOffer;
import static com.flipassistant.engine.EngineTestData.slots;
import static com.flipassistant.engine.EngineOverloads.suggest;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** On a free-to-play world members items cannot be traded: no BUY, SELL, MODIFY or ABORT for them. */
public class F2pWorldTest
{
	private static final int MEMBERS = 2000;
	private static final int F2P = 1000;

	private static Settings f2pWorld()
	{
		return medium().withF2pWorld(true);
	}

	private static Settings f2pOnlyMode()
	{
		return SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 0, true, false, Collections.<Integer>emptySet());
	}

	/** The members item has the bigger margin, so it outranks the F2P one. */
	private static Market twoItems()
	{
		return market(item(F2P).members(false).build(), item(MEMBERS, 2000, 2400).members(true).build());
	}

	@Test
	public void buysOnlyF2pItemsOnAnF2pWorld()
	{
		assertEquals(MEMBERS, suggest(twoItems(), account(100_000), medium()).itemId);
		Suggestion s = suggest(twoItems(), account(100_000), f2pWorld());
		assertEquals(SuggestionType.BUY, s.type);
		assertEquals(F2P, s.itemId);
	}

	@Test
	public void holdsTheSellOfAHeldMembersItemOnAnF2pWorld()
	{
		Market m = market(item(MEMBERS).members(true).build());
		Account a = account(0, slots(), held(new Holding(MEMBERS, 5, 900)));
		assertEquals(SuggestionType.SELL, suggest(m, a, medium()).type);
		assertEquals(SuggestionType.WAIT, suggest(m, a, f2pWorld()).type);
	}

	@Test
	public void stillSellsAHeldF2pItemOnAnF2pWorld()
	{
		Market m = market(item(F2P).members(false).build());
		Account a = account(0, slots(), held(new Holding(F2P, 5, 900)));
		Suggestion s = suggest(m, a, f2pWorld());
		assertEquals(SuggestionType.SELL, s.type);
		assertEquals(F2P, s.itemId);
	}

	@Test
	public void f2pOnlyModeOnAMembersWorldStillSellsAHeldMembersItem()
	{
		// the manual setting keeps members items out of new buys only; what is held can still be sold
		Market m = market(item(MEMBERS).members(true).build());
		Account a = account(0, slots(), held(new Holding(MEMBERS, 5, 900)));
		assertEquals(SuggestionType.SELL, suggest(m, a, f2pOnlyMode()).type);
	}

	@Test
	public void holdsAStopLossSellOfAMembersItemOnAnF2pWorld()
	{
		ItemMarket falling = ItemMarket.builder(MEMBERS)
			.latestLow(900L, NOW - 60)
			.latestHigh(1100L, NOW - 60)
			.avg1h(1100L, 1000L)
			.volume1h(1000, 1000)
			.buyLimit(1000L)
			.members(true)
			.fiveMinLow(920L, BUCKET_START)
			.build();
		Account a = account(0, slots(), held(new Holding(MEMBERS, 5, 1000, NOW - 1000)));
		assertEquals(SuggestionType.SELL, suggest(market(falling), a, medium()).type);
		assertNotEquals(SuggestionType.SELL, suggest(market(falling), a, f2pWorld()).type);
	}

	@Test
	public void neverRepricesAMembersOfferOnAnF2pWorld()
	{
		Market m = market(item(MEMBERS).members(true).build());
		Account a = account(0, slots(sellOffer(MEMBERS, 1200, 10, 0, 3, 1)), held());
		assertEquals(SuggestionType.MODIFY, suggest(m, a, medium()).type);
		assertEquals(SuggestionType.WAIT, suggest(m, a, f2pWorld()).type);
	}

	@Test
	public void neverAbortsAMembersBuyOnAnF2pWorld()
	{
		// under the manual F2P-only setting a running members buy is aborted; on an F2P world it cannot be touched
		Market m = market(item(MEMBERS).members(true).fiveMin(1000L, 1100L, BUCKET_START).build());
		Account a = account(0, slots(buyOffer(MEMBERS, 1001, 10, 0, 0.1, 1)), held());
		assertEquals(SuggestionType.ABORT, suggest(m, a, f2pOnlyMode()).type);
		assertEquals(SuggestionType.WAIT, suggest(m, a, f2pOnlyMode().withF2pWorld(true)).type);
	}

	@Test
	public void withF2pWorldKeepsEveryOtherSetting()
	{
		Settings base = new Settings(RiskLevel.HIGH, Horizon.SWING, 500, 2.5, true, true,
			Collections.singleton(7), 0.3, 0.1, 50L, Collections.singleton(8),
			Collections.singleton(new SkipKey(SuggestionType.SELL, 9, -1)), GuardModes.defaults(),
			Collections.singleton(10), true);
		Settings copy = base.withF2pWorld(true);
		assertFalse(base.f2pWorld);
		assertTrue(copy.f2pWorld);
		assertEquals(base.risk, copy.risk);
		assertEquals(base.horizon, copy.horizon);
		assertEquals(base.minProfit, copy.minProfit);
		assertEquals(base.minMarginPercent, copy.minMarginPercent, 0.0);
		assertEquals(base.f2pOnly, copy.f2pOnly);
		assertEquals(base.sellOnly, copy.sellOnly);
		assertEquals(base.blockedItemIds, copy.blockedItemIds);
		assertEquals(base.maxShare, copy.maxShare, 0.0);
		assertEquals(base.stopLoss, copy.stopLoss, 0.0);
		assertEquals(base.minHourlyVolume, copy.minHourlyVolume);
		assertEquals(base.skippedItemIds, copy.skippedItemIds);
		assertEquals(base.skippedKeys, copy.skippedKeys);
		assertSame(base.guardModes, copy.guardModes);
		assertEquals(base.historyReadyIds, copy.historyReadyIds);
		assertEquals(base.requireHistory, copy.requireHistory);
	}
}
