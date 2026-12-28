package com.flipassistant.engine;

import lombok.AllArgsConstructor;

import java.util.*;

/**
 * Per-item price history inputs for the guards. Pure data. The formulas mirror
 * pipeline/src/osrs_pipeline/guard_replay.py (spread_noise_pct, trend7d_pct, nature_instabuy).
 */
@AllArgsConstructor
public final class ItemHistory
{
	public static final long STEP_5M = 300;
	public static final long STEP_1H = 3600;
	public static final long NOISE_WINDOW_S = 24 * 3600;
	public static final long TREND_WINDOW_S = 7 * 24 * 3600;
	public static final long INSTABUY_LOOKBACK_S = 3600;
	public static final int MIN_NOISE_PAIRS = 12;
	public static final int MIN_TREND_POINTS = 24;

	/** One timeseries bucket. avgHigh / avgLow null = no trade on that side. */
	@AllArgsConstructor
	public static final class Bucket
	{
		public final long timestampSec;
		public final Long avgHigh;
		public final Long avgLow;
	}

	/** Median 5m mid-price change in percent over 24 h; null if too few pairs. */
	public final Double spreadNoisePct;
	/** 7-day avgLow change in percent over 1h buckets; null if too few points. */
	public final Double trend7dPct;
	public final int samples5m;
	public final int samples1h;
	/** Latest complete 5m avgHigh within the last hour; null if none. */
	public final Long instabuy5m;
	/** What {@link BuyRules} thinks of the past week; null = do not buy. */
	public final Double recordPct;

	public static ItemHistory of(List<Bucket> fiveMin, List<Bucket> oneHour, long nowSec, int itemId)
	{
		List<Bucket> s5 = sorted(fiveMin);
		List<Bucket> s1 = sorted(oneHour);
		Double trend = trend7dPct(s1, nowSec, STEP_1H);
		return new ItemHistory(spreadNoisePct(s5, nowSec), trend,
			s5.size(), s1.size(), instabuy5m(s5, nowSec), BuyRules.record(s1, trend, nowSec, itemId));
	}

	private static List<Bucket> sorted(List<Bucket> in)
	{
		List<Bucket> out = new ArrayList<>(in == null ? Collections.<Bucket>emptyList() : in);
		Collections.sort(out, (a, b) -> Long.compare(a.timestampSec, b.timestampSec));
		return out;
	}

	/** Median |mid_t - mid_(t-1)| / mid_(t-1) in percent over the 24 h before nowSec (consecutive 5m buckets). */
	public static Double spreadNoisePct(List<Bucket> rows, long nowSec)
	{
		return noisePct(rows, nowSec, STEP_5M, NOISE_WINDOW_S);
	}

	/** Same, for buckets of any length and any window (seconds). */
	static Double noisePct(List<Bucket> rows, long nowSec, long step, long window)
	{
		List<Double> mids = new ArrayList<>();
		List<Long> times = new ArrayList<>();
		for (Bucket b : sorted(rows))
		{
			if (b.avgHigh != null && b.avgLow != null && nowSec - window <= b.timestampSec
				&& b.timestampSec + step <= nowSec)
			{
				mids.add((b.avgHigh + b.avgLow) / 2.0);
				times.add(b.timestampSec);
			}
		}
		List<Double> changes = new ArrayList<>();
		for (int i = 1; i < mids.size(); i++)
		{
			double pm = mids.get(i - 1);
			if (times.get(i) - times.get(i - 1) == step && pm != 0)
			{
				changes.add(Math.abs(mids.get(i) - pm) / pm * 100);
			}
		}
		if (changes.size() < MIN_NOISE_PAIRS)
		{
			return null;
		}
		Collections.sort(changes);
		int n = changes.size();
		return n % 2 == 1 ? changes.get(n / 2) : (changes.get(n / 2 - 1) + changes.get(n / 2)) / 2.0;
	}

	/** (newest avgLow - oldest) / oldest in percent over the 7 days before nowSec; ended buckets only. */
	public static Double trend7dPct(List<Bucket> rows, long nowSec, long step)
	{
		List<Long> lows = new ArrayList<>();
		for (Bucket b : sorted(rows))
		{
			if (b.avgLow != null && nowSec - TREND_WINDOW_S <= b.timestampSec && b.timestampSec + step <= nowSec)
			{
				lows.add(b.avgLow);
			}
		}
		if (lows.size() < MIN_TREND_POINTS || lows.get(0) == 0)
		{
			return null;
		}
		long first = lows.get(0);
		long last = lows.get(lows.size() - 1);
		return (last - first) / (double) first * 100;
	}

	/** Latest complete 5m avgHigh within the last hour (mirrors nature_instabuy). */
	public static Long instabuy5m(List<Bucket> rows, long nowSec)
	{
		Long best = null;
		for (Bucket b : sorted(rows))
		{
			if (nowSec - INSTABUY_LOOKBACK_S <= b.timestampSec && b.timestampSec + STEP_5M <= nowSec
				&& b.avgHigh != null)
			{
				best = b.avgHigh;
			}
		}
		return best;
	}
}
