package com.flipassistant.engine;

import java.util.*;

/**
 * Guard G8: buy the items whose flips would have worked over the past week, and stay away from pumped, crashing and
 * jumpy ones. The numbers were chosen together in a one-year replay of Wiki prices.
 * This is a new way to pick buys, not one more filter: the G8 switch is temporary, for comparing the two.
 */
public final class BuyRules
{
	/** Most of the capital one item may take, and the most capital offers are sized by: larger offers lost money. */
	static final double MAX_SHARE = 0.10;
	public static final long CAPITAL_CAP = 10_000_000L;
	static final double MAX_MARGIN = 0.15;
	static final double MAX_TREND_PCT = 30;
	static final double MAX_NOISE_PCT = 3;
	/** Price history is downloaded for at most this many candidates. */
	static final int HISTORY_ITEMS = 40;
	/** The buy is drawn from this many of the best, so that players do not all compete for the same item. */
	static final int DRAW_FROM = 10;
	/** Differs between players, so each gets their own order. */
	static final long PLAYER = new Random().nextLong();

	/** A pretend buy must fill within BUY_HOURS, and sell within the next SELL_HOURS. */
	private static final int WEEK = 168, BUY_HOURS = 8, SELL_HOURS = 24;
	static final int HOURS = WEEK + BUY_HOURS + SELL_HOURS + 1;

	private BuyRules()
	{
	}

	static boolean on(Settings s)
	{
		return on(s.guardModes);
	}

	public static boolean on(GuardModes modes)
	{
		return modes.get(GuardModes.Guard.G8) == GuardMode.ON;
	}

	/** The most gp one item may take, given the share the risk level allows. */
	public static double itemCap(long totalCapital, double share)
	{
		return Math.min(totalCapital, CAPITAL_CAP) * Math.min(share, MAX_SHARE);
	}

	/** No buy can earn more than this. */
	public static double maxProfit(long totalCapital, double share)
	{
		return itemCap(totalCapital, share) * MAX_MARGIN;
	}

	/** The candidates worth downloading a price history for: the largest buys without a suspicious margin. */
	public static List<Candidate> shortlist(List<Candidate> candidates)
	{
		List<Candidate> out = new ArrayList<>(candidates);
		out.removeIf(c -> c.roi > MAX_MARGIN);
		out.sort(Comparator.comparingLong(c -> -c.buyPrice * c.quantity));
		return out.subList(0, Math.min(HISTORY_ITEMS, out.size()));
	}

	/** The candidates with a good record. The ten best come first, in an order that changes every hour. */
	static List<Candidate> rank(List<Candidate> candidates, Market market, long player)
	{
		Map<Candidate, Double> score = new HashMap<>();
		for (Candidate c : candidates)
		{
			ItemHistory h = market.get(c.itemId).history;
			if (h != null && h.recordPct != null && c.roi <= MAX_MARGIN)
			{
				score.put(c, h.recordPct * c.buyPrice * c.quantity);
			}
		}
		List<Candidate> out = new ArrayList<>(score.keySet());
		out.sort(Comparator.comparingDouble((Candidate c) -> -score.get(c)).thenComparingInt(c -> c.itemId));
		long seed = player + market.nowSec / 3600 * 0x9e3779b97f4a7c15L;
		out.subList(0, Math.min(DRAW_FROM, out.size()))
			.sort(Comparator.comparingLong(c -> new Random(seed ^ c.itemId * 0xbf58476d1ce4e5b9L).nextLong()));
		return out;
	}

	/**
	 * Average result (percent, after tax) of buying at the low and selling at the high of each hour of a week, pulled
	 * towards zero when there were few such flips. Null when the item should not be bought.
	 */
	static Double record(List<ItemHistory.Bucket> hourly, Double trendPct, long nowSec, int itemId)
	{
		Double noise = ItemHistory.noisePct(hourly, nowSec, ItemHistory.STEP_1H, 48 * 3600);
		if (trendPct == null || Math.abs(trendPct) > MAX_TREND_PCT || noise == null || noise > MAX_NOISE_PCT)
		{
			return null;
		}
		long[] high = new long[HOURS];
		long[] low = new long[HOURS];
		long first = nowSec / 3600 - HOURS;
		for (ItemHistory.Bucket b : hourly)
		{
			long t = b.timestampSec / 3600 - first;
			if (t >= 0 && t < HOURS)
			{
				high[(int) t] = b.avgHigh == null ? 0 : b.avgHigh;
				low[(int) t] = b.avgLow == null ? 0 : b.avgLow;
			}
		}
		double sum = 0;
		int flips = 0;
		for (int t = 0; t < WEEK; t++)
		{
			long buy = low[t] + EngineDefaults.PRICE_OFFSET_GP;
			long sell = high[t] - EngineDefaults.PRICE_OFFSET_GP;
			if (low[t] <= 0 || high[t] <= low[t] || sell - GeTax.tax(sell, itemId) <= buy)
			{
				continue;
			}
			int b = t + 1;
			while (b <= t + BUY_HOURS && (low[b] <= 0 || low[b] > buy))
			{
				b++;
			}
			if (b > t + BUY_HOURS)
			{
				continue; // the buy did not fill
			}
			long got = 0; // unsold units go at the last low
			for (int k = b + 1; k <= b + SELL_HOURS && got != sell; k++)
			{
				got = high[k] >= sell ? sell : low[k] > 0 ? low[k] : got;
			}
			if (got > 0)
			{
				// one odd price must not decide, so a flip counts as -50% to 20%
				sum += Math.max(-50, Math.min(20, 100.0 * (got - GeTax.tax(got, itemId) - buy) / buy));
				flips++;
			}
		}
		return sum > 0 ? (Double) (sum / (flips + 10)) : null;
	}
}
