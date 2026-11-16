package com.flipassistant.engine;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * What the player skipped, each held for the cooldown ({@link EngineDefaults#SKIP_COOLDOWN_SECONDS}). A skipped BUY
 * leaves its item out of BUY candidates; the other types are held by their {@link SkipKey}. In memory only.
 */
public final class SkipList
{
	private final Map<SkipKey, Long> skippedAtSec = new HashMap<>();

	/** Skip a BUY of the item as of nowSec (skipping it again restarts its cooldown). */
	public synchronized void skip(int itemId, long nowSec)
	{
		skip(new SkipKey(SuggestionType.BUY, itemId, -1), nowSec);
	}

	/** Skip this suggestion as of nowSec (skipping it again restarts its cooldown). */
	public synchronized void skip(SkipKey key, long nowSec)
	{
		skippedAtSec.put(key, nowSec);
	}

	/** Forget every skip (the player switched to another account). */
	public synchronized void clear()
	{
		skippedAtSec.clear();
	}

	/** Item ids of skipped BUYs whose cooldown has not ended at nowSec; ended skips are dropped. */
	public synchronized Set<Integer> active(long nowSec)
	{
		Set<Integer> out = new HashSet<>();
		for (SkipKey k : activeKeys(nowSec))
		{
			if (k.type == SuggestionType.BUY)
			{
				out.add(k.itemId);
			}
		}
		return out;
	}

	/** Every skip (any type) whose cooldown has not ended at nowSec; ended skips are dropped. */
	public synchronized Set<SkipKey> activeKeys(long nowSec)
	{
		Set<SkipKey> out = new HashSet<>();
		Iterator<Map.Entry<SkipKey, Long>> it = skippedAtSec.entrySet().iterator();
		while (it.hasNext())
		{
			Map.Entry<SkipKey, Long> e = it.next();
			if (nowSec - e.getValue() >= EngineDefaults.SKIP_COOLDOWN_SECONDS)
			{
				it.remove();
			}
			else
			{
				out.add(e.getKey());
			}
		}
		return out;
	}
}
