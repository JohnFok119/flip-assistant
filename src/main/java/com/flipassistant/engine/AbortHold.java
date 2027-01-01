package com.flipassistant.engine;

import java.util.*;

/**
 * Remembers, in memory only, which buy offers an ABORT was shown for, so the advice stays steady for a while.
 * Keyed by slot position, item, offer price and trading style, so a change of style judges the offer afresh; it starts
 * empty after a restart.
 */
public final class AbortHold
{
	private final Map<String, Long> lastAbortSec = new HashMap<>();

	private static String key(Slot s, Horizon h)
	{
		return s.index + "|" + s.itemId + "|" + s.price + "|" + h;
	}

	/** Records that an ABORT is (still) being shown for the offer at nowSec. */
	synchronized void abortShown(Slot s, Horizon h, long nowSec)
	{
		lastAbortSec.put(key(s, h), nowSec);
	}

	/** True when an ABORT was shown for the offer at most holdSec ago. Entries past that are forgotten. */
	synchronized boolean holds(Slot s, Horizon h, long nowSec, long holdSec)
	{
		Iterator<Map.Entry<String, Long>> it = lastAbortSec.entrySet().iterator();
		while (it.hasNext())
		{
			if (nowSec - it.next().getValue() > holdSec)
			{
				it.remove();
			}
		}
		return lastAbortSec.containsKey(key(s, h));
	}

	synchronized void release(Slot s, Horizon h)
	{
		lastAbortSec.remove(key(s, h));
	}
}
