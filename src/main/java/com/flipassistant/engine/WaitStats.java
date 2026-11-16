package com.flipassistant.engine;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Per-item "worth the wait" fill stats from 5m history. Pure value holder: no JSON or RuneLite types. */
public final class WaitStats
{
	/** One item's stats: share of starts that fill within 1, 8 and 24 hours, and the typical wait and margin. */
	public static final class WaitStat
	{
		public final double p1h;
		public final double p8h;
		public final double p24h;
		/** Median hours to fill over starts that fill within 24 h; null when none did. */
		public final Double medianHours;
		public final double medianNetMarginPct;
		public final int samples;

		public WaitStat(double p1h, double p8h, double p24h, Double medianHours, double medianNetMarginPct, int samples)
		{
			this.p1h = p1h;
			this.p8h = p8h;
			this.p24h = p24h;
			this.medianHours = medianHours;
			this.medianNetMarginPct = medianNetMarginPct;
			this.samples = samples;
		}
	}

	private static final WaitStats EMPTY = new WaitStats(Collections.emptyMap());

	private final Map<Integer, WaitStat> items;

	public WaitStats(Map<Integer, WaitStat> items)
	{
		this.items = Collections.unmodifiableMap(new HashMap<>(items));
	}

	public static WaitStats empty()
	{
		return EMPTY;
	}

	/** The item's stats, or null when it has none. */
	public WaitStat get(int itemId)
	{
		return items.get(itemId);
	}

	public int size()
	{
		return items.size();
	}
}
