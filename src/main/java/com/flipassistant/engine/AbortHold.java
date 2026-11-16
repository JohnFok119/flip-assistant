package com.flipassistant.engine;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Remembers, in memory only, which buy offers an ABORT was shown for, so the advice stays steady for a while.
 * Keyed by slot position, item and offer price; it starts empty after a restart.
 */
public final class AbortHold
{
	private final Map<String, Long> lastAbortSec = new HashMap<>();

	private static String key(Slot s)
	{
		return s.index + "|" + s.itemId + "|" + s.price;
	}

	/** Records that an ABORT is (still) being shown for the offer at nowSec. */
	synchronized void abortShown(Slot s, long nowSec)
	{
		lastAbortSec.put(key(s), nowSec);
	}

	/** True when an ABORT was shown for the offer at most holdSec ago. Entries past that are forgotten. */
	synchronized boolean holds(Slot s, long nowSec, long holdSec)
	{
		Iterator<Map.Entry<String, Long>> it = lastAbortSec.entrySet().iterator();
		while (it.hasNext())
		{
			if (nowSec - it.next().getValue() > holdSec)
			{
				it.remove();
			}
		}
		return lastAbortSec.containsKey(key(s));
	}

	synchronized void release(Slot s)
	{
		lastAbortSec.remove(key(s));
	}
}
