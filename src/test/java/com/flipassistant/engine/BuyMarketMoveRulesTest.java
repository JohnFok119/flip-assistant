package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.buyOffer;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;

/** Swing buys the market moves against: raise (R1), ran-away cancel (R2), margin-gone cancel (R3), steady advice (R4). */
public class BuyMarketMoveRulesTest
{
	private static final long MIN_PROFIT = 100;

	private static Settings swing()
	{
		return SettingsOf.of(RiskLevel.MEDIUM, Horizon.SWING, MIN_PROFIT, false, false, Collections.<Integer>emptySet());
	}

	/** Swing market buy price = low + 1, sell price = high - 1. Prices stamped at the given time. */
	private static Market market(long low, long high, long at)
	{
		ItemMarket m = item(1000, low, high).latestLow(low, at - 60).latestHigh(high, at - 60).build();
		return new Market(at, Collections.singletonList(m));
	}

	/** A 10-unit buy at the given price that rested the given minutes at NOW. */
	private static Account bid(long price, double minutes)
	{
		return account(0, slots(buyOffer(1000, price, 10, 0, minutes / 60.0, 0.1)), held());
	}

	@Test
	public void r1RaisesWhenTheRaisedPriceStillEarnsTheMinimum()
	{
		// market +6% (buy 1001 vs bid 940), margin 77 x 10 = 770 >= 100: raise
		Suggestion s = EngineOverloads.suggest(market(1000, 1100, NOW), bid(940, 31), swing());
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(1001, s.price);
	}

	@Test
	public void r2AbortsWhenTheMarketRanAwayAndNoProfitableRaise()
	{
		// market buy 1001 vs bid 940 (+6.5%), sell 1001 so a raise earns nothing, rested 31 min
		Suggestion s = EngineOverloads.suggest(market(1000, 1002, NOW), bid(940, 31), swing());
		assertEquals(SuggestionType.ABORT, s.type);
	}

	@Test
	public void oldHourlyAveragesNeverCancelABuy()
	{
		// the same market as above, but its averages are 12 hours old
		ItemMarket old = item(1000, 1000, 1002).bucket1hStart(NOW - 12 * 3600).build();
		assertEquals(SuggestionType.ABORT, EngineOverloads.suggest(EngineTestData.market(item(1000, 1000, 1002)
			.bucket1hStart(NOW - 3 * 3600).build()), bid(940, 31), swing()).type);
		assertEquals(SuggestionType.WAIT, EngineOverloads.suggest(EngineTestData.market(old), bid(940, 31), swing()).type);
	}

	@Test
	public void r2KeepsABuyWhoseProfitableRaiseIsNotDueYet()
	{
		// expected fill 1 h: the raise is due at 2 h. Market +6%, a raise to 1001 still earns 770 >= 100.
		Account a = account(0, slots(buyOffer(1000, 940, 10, 0, 31 / 60.0, 1.0)), held());
		assertEquals(SuggestionType.WAIT, EngineOverloads.suggest(market(1000, 1100, NOW), a, swing()).type);
		Account due = account(0, slots(buyOffer(1000, 940, 10, 0, 121 / 60.0, 1.0)), held());
		Suggestion s = EngineOverloads.suggest(market(1000, 1100, NOW), due, swing());
		assertEquals(SuggestionType.MODIFY, s.type);
		assertEquals(1001, s.price);
	}

	@Test
	public void r2WaitsBeforeThirtyMinutes()
	{
		assertEquals(SuggestionType.WAIT,
			EngineOverloads.suggest(market(1000, 1002, NOW), bid(940, 20), swing()).type);
	}

	@Test
	public void r3MarginGoneNearMarketWaitsUnderAnHourThenAborts()
	{
		// bid 985, market buy 1001 (+1.6%), sell 1001: no profit at the bid
		assertEquals(SuggestionType.WAIT,
			EngineOverloads.suggest(market(1000, 1002, NOW), bid(985, 59), swing()).type);
		assertEquals(SuggestionType.ABORT,
			EngineOverloads.suggest(market(1000, 1002, NOW), bid(985, 61), swing()).type);
	}

	@Test
	public void r4AbortHoldsWhileProfitWobblesAroundZero()
	{
		AbortHold hold = new AbortHold();
		Account a = bid(985, 61);
		assertEquals(SuggestionType.ABORT, EngineOverloads.suggest(market(1000, 1002, NOW), a, swing(), hold).type);
		// 2 min later the bid earns exactly 100 (>= minimum but under 1.5x): ABORT holds
		assertEquals(SuggestionType.ABORT,
			EngineOverloads.suggest(market(1000, 1016, NOW + 120), a, swing(), hold).type);
	}

	@Test
	public void r4HoldBelongsToTheStyleItWasMadeUnder()
	{
		AbortHold hold = new AbortHold();
		Account a = bid(985, 80); // long enough for Quick, not for Long
		Settings quick = SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, MIN_PROFIT, false, false, Collections.<Integer>emptySet());
		Settings longer = SettingsOf.of(RiskLevel.MEDIUM, Horizon.LONG, MIN_PROFIT, false, false, Collections.<Integer>emptySet());
		Market noMargin = EngineTestData.market(item(1000, 1000, 1002).fiveMin(1000L, 1002L, NOW - 600).build());
		assertEquals(SuggestionType.ABORT, EngineOverloads.suggest(noMargin, a, quick, hold).type);
		assertEquals(SuggestionType.WAIT, EngineOverloads.suggest(noMargin, a, longer, hold).type);
		// back on Quick inside the ten minutes, with nothing new to cancel for: still steady
		assertEquals(SuggestionType.ABORT, EngineOverloads.suggest(market(1000, 1016, NOW + 120), a, quick, hold).type);
	}

	@Test
	public void r4AbortDropsAtOnceWhenProfitClearlyReturns()
	{
		AbortHold hold = new AbortHold();
		Account a = bid(985, 61);
		assertEquals(SuggestionType.ABORT, EngineOverloads.suggest(market(1000, 1002, NOW), a, swing(), hold).type);
		// 2 min later the bid earns 160 >= 1.5 x 100 and >= 100 + 10: back to WAIT
		assertEquals(SuggestionType.WAIT,
			EngineOverloads.suggest(market(1000, 1021, NOW + 120), a, swing(), hold).type);
	}

	@Test
	public void r4HoldEndsAfterTenMinutes()
	{
		AbortHold hold = new AbortHold();
		Account a = bid(985, 61);
		assertEquals(SuggestionType.ABORT, EngineOverloads.suggest(market(1000, 1002, NOW), a, swing(), hold).type);
		assertEquals(SuggestionType.WAIT,
			EngineOverloads.suggest(market(1000, 1016, NOW + 660), a, swing(), hold).type);
	}

	@Test
	public void r4HoldKeptAbortDoesNotRestartTheTenMinuteClock()
	{
		AbortHold hold = new AbortHold();
		Account a = bid(985, 61);
		assertEquals(SuggestionType.ABORT, EngineOverloads.suggest(market(1000, 1002, NOW), a, swing(), hold).type);
		// profit back to exactly the minimum (under the "clearly returned" level): the hold keeps the ABORT
		assertEquals(SuggestionType.ABORT,
			EngineOverloads.suggest(market(1000, 1016, NOW + 120), a, swing(), hold).type);
		assertEquals(SuggestionType.ABORT,
			EngineOverloads.suggest(market(1000, 1016, NOW + 400), a, swing(), hold).type);
		// ABORT_HOLD_SECONDS + 1 after the first ABORT the hold has expired, however often it was re-read since
		assertEquals(SuggestionType.WAIT, EngineOverloads.suggest(
			market(1000, 1016, NOW + EngineDefaults.ABORT_HOLD_SECONDS + 1), a, swing(), hold).type);
	}
}
