package com.flipassistant.engine;

/**
 * What a buy is likely to bring, for the card only: the projected profit and time assume a full fill at both prices.
 * Fitted on replayed market history (tasks/engine-replay/RESULTS.md). Ranking and logs keep the projected numbers.
 */
public final class Likely
{
	private Likely()
	{
	}

	/** Half of the first 60K of the projected profit and a tenth of the rest: big promises come true least often. */
	public static long profit(long projected)
	{
		return Math.round(0.5 * Math.min(projected, 60_000) + 0.1 * Math.max(0, projected - 60_000));
	}

	/** Hours from placing the buy to the last sale. */
	public static double hours(double projected, Horizon h)
	{
		return h == Horizon.QUICK ? 3.5 * projected : (h == Horizon.LONG ? 12 : 3) + 2.5 * projected;
	}
}
