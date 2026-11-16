package com.flipassistant.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Player state the engine reads. Free slots = totalSlots minus the non-empty entries in slots. */
public final class Account
{
	/** Gp available to spend on a buy: carried coins and platinum + uncollected coins + bank coins when counted. */
	public final long cash;
	public final List<Slot> slots;
	public final List<Holding> held;
	public final Map<Integer, BuyLimitUsage> buyLimitUsage;
	public final int reservedSlots;
	public final int totalSlots;
	/** Gp waiting uncollected in the slots. Already counted in cash. */
	public final long uncollectedCoins;
	/** Bank coins counted as capital (0 when the toggle is off or the bank was never seen). Already counted in cash. */
	public final long bankCoins;
	/**
	 * Everything the player has to trade with: available cash + gp locked in active buys + held items at their
	 * average buy price. A buy's per-item share is taken from this, then capped by the cash available.
	 */
	public final long totalCapital;

	public Account(long cash, List<Slot> slots, List<Holding> held, Map<Integer, BuyLimitUsage> buyLimitUsage,
		int reservedSlots, int totalSlots)
	{
		this(cash, slots, held, buyLimitUsage, reservedSlots, totalSlots, 0);
	}

	/** Total capital = cash, no bank coins. */
	public Account(long cash, List<Slot> slots, List<Holding> held, Map<Integer, BuyLimitUsage> buyLimitUsage,
		int reservedSlots, int totalSlots, long uncollectedCoins)
	{
		this(cash, slots, held, buyLimitUsage, reservedSlots, totalSlots, uncollectedCoins, 0, cash);
	}

	public Account(long cash, List<Slot> slots, List<Holding> held, Map<Integer, BuyLimitUsage> buyLimitUsage,
		int reservedSlots, int totalSlots, long uncollectedCoins, long bankCoins, long totalCapital)
	{
		this.uncollectedCoins = uncollectedCoins;
		this.bankCoins = bankCoins;
		this.totalCapital = totalCapital;
		this.cash = cash;
		this.slots = Collections.unmodifiableList(new ArrayList<>(slots));
		this.held = Collections.unmodifiableList(new ArrayList<>(held));
		this.buyLimitUsage = Collections.unmodifiableMap(new HashMap<>(buyLimitUsage));
		this.reservedSlots = reservedSlots;
		this.totalSlots = totalSlots;
	}

	/** Reserved slots 0, 8 slots total. */
	public Account(long cash, List<Slot> slots, List<Holding> held, Map<Integer, BuyLimitUsage> buyLimitUsage)
	{
		this(cash, slots, held, buyLimitUsage, 0, EngineDefaults.TOTAL_SLOTS);
	}

	/** Coins and platinum the player carries (cash without the uncollected and bank coins). */
	public long carriedCash()
	{
		return cash - uncollectedCoins - bankCoins;
	}

	public int freeSlots()
	{
		int used = 0;
		for (Slot s : slots)
		{
			if (!s.empty)
			{
				used++;
			}
		}
		return Math.max(0, totalSlots - used);
	}
}
