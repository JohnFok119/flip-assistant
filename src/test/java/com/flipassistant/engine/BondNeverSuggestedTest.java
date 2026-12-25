package com.flipassistant.engine;

import org.junit.Test;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.buyOffer;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** A bought bond is untradeable, so it is never a flip; a bond the player buys for themselves is left alone. */
public class BondNeverSuggestedTest
{
	private static final int BOND = EngineDefaults.BOND_ITEM_ID;

	@Test
	public void aBondIsNeverABuyCandidate()
	{
		assertEquals(ReasonCode.NOT_RESELLABLE, ItemEvaluator.itemRejection(item(BOND).build(), NOW, medium()));
		assertTrue(SuggestionEngine.rankCandidates(market(item(BOND).build()), account(5_000_000), medium()).isEmpty());
		// the same market for another item is a flip, so the bond rule is what rejects it
		assertEquals(1, SuggestionEngine.rankCandidates(market(item(4151).build()), account(5_000_000), medium()).size());
	}

	@Test
	public void aBondThePlayerIsBuyingIsNeverCancelledOrRepriced()
	{
		Account a = account(5_000_000, slots(buyOffer(BOND, 500, 1, 0, 48, 0.1)), held());
		assertEquals(SuggestionType.WAIT, EngineOverloads.suggest(market(item(BOND).build()), a, medium()).type);
	}

	@Test
	public void aHeldBondIsNeverSuggestedForSale()
	{
		Account a = account(5_000_000, slots(), held(new Holding(BOND, 1, 500)));
		assertEquals(SuggestionType.WAIT, EngineOverloads.suggest(market(item(BOND).build()), a, medium()).type);
	}
}
