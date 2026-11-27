package com.flipassistant.engine;

import static com.flipassistant.engine.EngineTestData.NOW;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

/** A running buy of an item blocks every sell (and collect-for-sell) of that item; ABORT stays the exit. */
public class RunningBuyBlocksSellTest
{
	private static final int X = 1603;
	private static final int Y = 4151;

	@Test
	public void runningBuyBlocksStopLossSellAndAbortsWhenMarginIsGone()
	{
		// margin gone (low 1000, high 1010) and the holding bought at 2000 is far below the stop loss
		Market market = EngineTestData.market(
			EngineTestData.item(X, 1000, 1010).fiveMin(1000L, 1010L, EngineTestData.BUCKET_START).build());
		Account a = EngineTestData.account(0, EngineTestData.slots(EngineTestData.buyOffer(X, 669, 1430, 189, 0.2, 10)),
			EngineTestData.held(new Holding(X, 189, 2000)));
		Suggestion s = EngineOverloads.suggest(market, a, EngineTestData.medium());
		assertEquals(SuggestionType.ABORT, s.type);
	}

	@Test
	public void runningBuyBlocksStopLossSellWhenMarginIsFine()
	{
		Market market = EngineTestData.market(EngineTestData.item(X).build());
		Account a = EngineTestData.account(0, EngineTestData.slots(EngineTestData.buyOffer(X, 669, 1430, 189, 0.1, 10)),
			EngineTestData.held(new Holding(X, 189, 2000)));
		Suggestion s = EngineOverloads.suggest(market, a, EngineTestData.medium());
		assertNotEquals(SuggestionType.SELL, s.type);
		assertNotEquals(SuggestionType.COLLECT, s.type);
	}

	@Test
	public void finishedBuyWithUnitsInTheSlotCollectsFirstThenSells()
	{
		Market market = EngineTestData.market(EngineTestData.item(X).build());
		Account a = EngineTestData.account(0, EngineTestData.slots(
			EngineOverloads.offer(X, true, 669, 189, 189, NOW - 3600, 10, true, true, 0L)),
			EngineTestData.held(new Holding(X, 189, 669)));
		Suggestion s = EngineOverloads.suggest(market, a, EngineTestData.medium());
		assertEquals(SuggestionType.COLLECT, s.type);
		assertEquals(ReasonCode.COLLECT_FOR_SELL, s.reason);
	}

	@Test
	public void finishedBuyWithUnitsInInventoryAllowsSell()
	{
		Market market = EngineTestData.market(EngineTestData.item(X).build());
		Account a = EngineTestData.account(0, EngineTestData.slots(
			EngineOverloads.offer(X, true, 669, 189, 189, NOW - 3600, 10, false, true, 0L)),
			EngineTestData.held(new Holding(X, 189, 669)));
		assertEquals(SuggestionType.SELL, EngineOverloads.suggest(market, a, EngineTestData.medium()).type);
	}

	@Test
	public void runningBuyOfXDoesNotBlockSellingY()
	{
		Market market = EngineTestData.market(EngineTestData.item(X).build(), EngineTestData.item(Y).build());
		Account a = EngineTestData.account(0, EngineTestData.slots(EngineTestData.buyOffer(X, 669, 1430, 189, 0.1, 10)),
			EngineTestData.held(new Holding(Y, 10, 900)));
		Suggestion s = EngineOverloads.suggest(market, a, EngineTestData.medium());
		assertEquals(SuggestionType.SELL, s.type);
		assertEquals(Y, s.itemId);
	}
}
