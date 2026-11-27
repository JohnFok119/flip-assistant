package com.flipassistant.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Shared builders for the engine tests. */
final class EngineTestData
{
	private EngineTestData()
	{
	}

	static final long NOW = 1_000_000L;

	/** Start of a completed 5m bucket well before NOW, for tests that need the stop-loss confirmation. */
	static final long BUCKET_START = NOW - 400;

	/**
	 * A fresh, liquid, non-exempt item: latest low 1000 / high 1100 (so buy 1001, sell 1099,
	 * tax 21, net margin 77), 1h averages the same, 1000 units/hour each side, limit 1000.
	 */
	static ItemMarket.Builder item(int id)
	{
		return ItemMarket.builder(id)
			.latestLow(1000L, NOW - 60)
			.latestHigh(1100L, NOW - 60)
			.avg1h(1100L, 1000L)
			.volume1h(1000, 1000)
			.buyLimit(1000L);
	}

	static ItemMarket.Builder item(int id, long low, long high)
	{
		return ItemMarket.builder(id)
			.latestLow(low, NOW - 60)
			.latestHigh(high, NOW - 60)
			.avg1h(high, low)
			.volume1h(1000, 1000)
			.buyLimit(1000L);
	}

	static Market market(ItemMarket... items)
	{
		return new Market(NOW, Arrays.asList(items));
	}

	static Settings settings(RiskLevel risk, Horizon horizon)
	{
		return SettingsOf.of(risk, horizon, 0, false, false, Collections.<Integer>emptySet());
	}

	static Settings medium()
	{
		return settings(RiskLevel.MEDIUM, Horizon.QUICK);
	}

	static Account account(long cash)
	{
		return new Account(cash, Collections.<Slot>emptyList(), Collections.<Holding>emptyList(),
			Collections.<Integer, BuyLimitUsage>emptyMap());
	}

	static Account account(long cash, List<Slot> slots, List<Holding> held)
	{
		return new Account(cash, slots, held, Collections.<Integer, BuyLimitUsage>emptyMap());
	}

	static Account account(long cash, List<Slot> slots, List<Holding> held, int reserved)
	{
		return new Account(cash, slots, held, new HashMap<Integer, BuyLimitUsage>(), reserved, 8);
	}

	static Account accountWithUsage(long cash, int itemId, BuyLimitUsage usage)
	{
		Map<Integer, BuyLimitUsage> m = new HashMap<>();
		m.put(itemId, usage);
		return new Account(cash, Collections.<Slot>emptyList(), Collections.<Holding>emptyList(), m);
	}

	static List<Slot> slots(Slot... s)
	{
		return new ArrayList<>(Arrays.asList(s));
	}

	static List<Holding> held(Holding... h)
	{
		return new ArrayList<>(Arrays.asList(h));
	}

	/** An active buy offer placed hoursAgo hours before NOW. */
	static Slot buyOffer(int itemId, long price, long qty, long filled, double hoursAgo, double expectedHours)
	{
		return EngineOverloads.offer(itemId, true, price, qty, filled, NOW - (long) (hoursAgo * 3600), expectedHours, false);
	}

	static Slot sellOffer(int itemId, long price, long qty, long filled, double hoursAgo, double expectedHours)
	{
		return EngineOverloads.offer(itemId, false, price, qty, filled, NOW - (long) (hoursAgo * 3600), expectedHours, false);
	}

	/** Seven filler offers on an item that is not in the market, so the engine ignores them. */
	static List<Slot> fillerSlots(int count)
	{
		List<Slot> out = new ArrayList<>();
		for (int i = 0; i < count; i++)
		{
			out.add(buyOffer(9999, 10, 10, 0, 0, 10));
		}
		return out;
	}

	static Settings withBlocked(int... ids)
	{
		HashSet<Integer> b = new HashSet<>();
		for (int i : ids)
		{
			b.add(i);
		}
		return SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false, b);
	}
}
