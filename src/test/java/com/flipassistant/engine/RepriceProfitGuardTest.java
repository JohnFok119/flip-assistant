package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;

import static com.flipassistant.engine.EngineTestData.BUCKET_START;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.buyOffer;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.sellOffer;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;

/**
 * A re-price of a buy must not suggest a price that earns nothing. Logged case: a Swing buy of an Amethyst dart tip
 * was re-priced up to 322 with a projected profit of 0, after an abort had been shown for the same offer.
 */
public class RepriceProfitGuardTest
{
	private static Settings swing(long minProfit)
	{
		return new Settings(RiskLevel.MEDIUM, Horizon.SWING, minProfit, false, false, Collections.<Integer>emptySet());
	}

	/** Swing buy 1001 / sell 1001 (1h averages 1000 / 1002): net margin is below zero after tax. */
	private static ItemMarket flat()
	{
		return item(1000, 1000, 1002).build();
	}

	@Test
	public void doesNotRepriceABuyWhoseNewPriceEarnsNothing()
	{
		// waited 2 h of a 0.5 h expected fill, past the swing minimum wait; no 5m bucket, so no abort either
		Suggestion s = SuggestionEngine.suggest(market(flat()),
			account(0, slots(buyOffer(1000, 990, 10, 0, 0.75, 0.1)), held()), swing(0));
		assertEquals(SuggestionType.WAIT, s.type);
	}

	@Test
	public void abortStaysAbortWhenTheFiveMinuteConfirmationLapses()
	{
		ItemMarket confirmed = item(1000, 1000, 1002).fiveMin(1000L, 1002L, BUCKET_START).build();
		Suggestion first = SuggestionEngine.suggest(market(confirmed),
			account(0, slots(buyOffer(1000, 990, 10, 0, 1.5, 0.1)), held()), swing(0));
		assertEquals(SuggestionType.ABORT, first.type);
		// next tick the 5m data is gone: still not a MODIFY (the margin-gone rule keeps the ABORT)
		Suggestion second = SuggestionEngine.suggest(market(flat()),
			account(0, slots(buyOffer(1000, 990, 10, 0, 1.5, 0.1)), held()), swing(0));
		assertEquals(SuggestionType.ABORT, second.type);
	}

	@Test
	public void doesNotRepriceABuyBelowTheMinimumProfit()
	{
		// default item: margin 77 x 7 remaining = 539 gp, under a 10,000 gp minimum
		Suggestion s = SuggestionEngine.suggest(market(item(1000).build()),
			account(0, slots(buyOffer(1000, 990, 10, 3, 0.75, 0.1)), held()), swing(10_000));
		assertEquals(SuggestionType.WAIT, s.type);
	}

	@Test
	public void stillRepricesAProfitableBuy()
	{
		Suggestion s = SuggestionEngine.suggest(market(item(1000).build()),
			account(0, slots(buyOffer(1000, 990, 10, 3, 2.5, 1)), held()), swing(500));
		assertEquals(SuggestionType.MODIFY, s.type);
	}

	@Test
	public void aBuyOnAnItemWithNoSellPriceDoesNotThrow()
	{
		// no 1h average high and no latest high: the sell price is missing
		ItemMarket noSell = ItemMarket.builder(1000)
			.latestLow(1000L, EngineTestData.NOW - 60)
			.avg1h(null, 1000L)
			.volume1h(1000, 1000)
			.buyLimit(1000L)
			.build();
		Settings s = swing(0);
		for (double hours : new double[] {0.25, 0.75, 1.5, 3.0})
		{
			Suggestion out = SuggestionEngine.suggest(market(noSell),
				account(0, slots(buyOffer(1000, 990, 10, 0, hours, 0.1)), held()), s);
			assertEquals(SuggestionType.WAIT, out.type);
		}
	}

	@Test
	public void aMarketWithSomeItemsMissingPricesDoesNotThrow()
	{
		ItemMarket noSell = ItemMarket.builder(1000).latestLow(1000L, EngineTestData.NOW - 60).avg1h(null, 1000L)
			.volume1h(1000, 1000).buyLimit(1000L).build();
		ItemMarket nothing = ItemMarket.builder(1001).build();
		ItemMarket noBuy = ItemMarket.builder(1002).latestHigh(1100L, EngineTestData.NOW - 60).avg1h(1100L, null)
			.volume1h(1000, 1000).buyLimit(1000L).build();
		Market all = market(noSell, nothing, noBuy, item(1003).build());
		for (Settings s : new Settings[] {swing(0), EngineTestData.medium()})
		{
			SuggestionEngine.suggest(all, account(1_000_000, slots(
				buyOffer(1000, 990, 10, 0, 2.0, 0.1), buyOffer(1001, 990, 10, 0, 2.0, 0.1),
				buyOffer(1002, 990, 10, 0, 2.0, 0.1), sellOffer(1002, 1200, 10, 0, 2.0, 0.1)), held()), s);
		}
	}
}
