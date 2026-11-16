package com.flipassistant.engine;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Market snapshot: the current time plus price data per item, and the bundled wait stats. */
public final class Market
{
	public final long nowSec;
	/** Per-item fill stats from history; never null ({@link WaitStats#empty()} when there are none). */
	public final WaitStats waitStats;
	private final Map<Integer, ItemMarket> items = new LinkedHashMap<>();

	public Market(long nowSec, Collection<ItemMarket> items)
	{
		this(nowSec, items, null);
	}

	public Market(long nowSec, Collection<ItemMarket> items, WaitStats waitStats)
	{
		this.nowSec = nowSec;
		this.waitStats = waitStats == null ? WaitStats.empty() : waitStats;
		for (ItemMarket m : items)
		{
			this.items.put(m.itemId, m);
		}
	}

	/** A new Market with these items replacing the ones of the same id (this Market is unchanged). */
	public Market withItems(Collection<ItemMarket> replacements)
	{
		Map<Integer, ItemMarket> merged = new LinkedHashMap<>(items);
		for (ItemMarket m : replacements)
		{
			merged.put(m.itemId, m);
		}
		return new Market(nowSec, merged.values(), waitStats);
	}

	public ItemMarket get(int itemId)
	{
		return items.get(itemId);
	}

	public Collection<ItemMarket> items()
	{
		return Collections.unmodifiableCollection(items.values());
	}
}
