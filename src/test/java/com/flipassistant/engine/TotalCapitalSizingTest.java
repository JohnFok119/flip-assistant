package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static com.flipassistant.engine.EngineTestData.settings;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;

/** A buy's per-item share comes from the total capital, never more than the cash available to spend. */
public class TotalCapitalSizingTest
{
	/** Liquid item, buy price 1001, so volume (10,000 units) and the limit never bind next to the money caps. */
	private static ItemMarket liquid()
	{
		return item(1000).volume1h(100_000, 100_000).buyLimit(null).build();
	}

	private static Account account(long cash, long bankCoins, long totalCapital)
	{
		return new Account(cash, Collections.<Slot>emptyList(), held(), new HashMap<Integer, BuyLimitUsage>(), 0, 8,
			0, bankCoins, totalCapital);
	}

	private static Suggestion buy(Account a, Settings s)
	{
		return EngineOverloads.suggest(market(liquid()), a, s);
	}

	@Test
	public void totalCapitalSetsTheShareEvenWhenCashIsSmaller()
	{
		// 4.6M carried + 3M in the bank counted = 7.6M to spend; 11M in total. Medium 20% of 11M = 2.2M.
		Suggestion s = buy(account(7_600_000, 3_000_000, 11_000_000), medium());
		assertEquals(SuggestionType.BUY, s.type);
		assertEquals(2_200_000 / 1001, s.quantity); // 2197
	}

	@Test
	public void withTheBankOffTheShareStillComesFromTotalCapital()
	{
		// 4.6M carried, bank not counted, 11M in total (the rest is stock and offers): 2.2M, not 20% of the cash
		Suggestion s = buy(account(4_600_000, 0, 11_000_000), medium());
		assertEquals(2_200_000 / 1001, s.quantity);
	}

	@Test
	public void cashAvailableCapsTheShareWhenTheShareIsBigger()
	{
		// High 35% of 20M = 7M, but only 4.6M can be spent: capped at the cash
		Suggestion s = buy(account(4_600_000, 0, 20_000_000), settings(RiskLevel.HIGH, Horizon.QUICK));
		assertEquals(4_600_000 / 1001, s.quantity); // 4595
	}

	@Test
	public void theOldCashShareIsWhatTheCashOnlyOverloadStillGives()
	{
		ItemMarket m = liquid();
		// no total given: the cash is the capital, so 20% of 4.6M (the old rule)
		assertEquals(4_600_000 / 5 / 1001,
			EngineOverloads.evaluate(m, NOW, 4_600_000, null, medium()).quantity); // 919
		// the same cash with 11M of total capital behind it sizes to 2.2M
		assertEquals(2_200_000 / 1001,
			EngineOverloads.evaluate(m, NOW, 4_600_000, 11_000_000, null, medium()).quantity);
	}

	@Test
	public void carriedCashLeavesOutUncollectedAndBankCoins()
	{
		Account a = new Account(10_000_000, Collections.<Slot>emptyList(), held(),
			new HashMap<Integer, BuyLimitUsage>(), 0, 8, 1_500_000, 3_000_000, 12_000_000);
		assertEquals(5_500_000, a.carriedCash());
	}

	@Test
	public void theOtherAccountConstructorsMakeCashTheCapital()
	{
		Account a = new Account(80_000, Collections.<Slot>emptyList(), held(),
			Collections.<Integer, BuyLimitUsage>emptyMap(), 0, 8, 5_000);
		assertEquals(80_000, a.totalCapital);
		assertEquals(0, a.bankCoins);
		assertEquals(75_000, a.carriedCash());
	}

	@Test
	public void collectingFirstStillComesBeforeWithdrawing()
	{
		// the buy costs more than the 4,000 carried; 95,832 waits in a finished sell and 5M sits in the bank
		Slot finishedSell = EngineOverloads.offer(1000, false, 1099, 10, 10, NOW - 100, 1, true, true);
		Account a = new Account(4_000 + 95_832 + 5_000_000, slots(finishedSell), held(),
			new HashMap<Integer, BuyLimitUsage>(), 0, 8, 95_832, 5_000_000, 6_000_000);
		Suggestion s = EngineOverloads.suggest(market(item(2000).build()), a, medium());
		assertEquals(SuggestionType.COLLECT, s.type);
		assertEquals(ReasonCode.COLLECT_FOR_FUNDS, s.reason);
	}
}
