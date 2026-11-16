package com.flipassistant.engine;

/** Units bought of one item in the current 4-hour buy-limit window, and when that window started. */
public final class BuyLimitUsage
{
	public final long unitsBought;
	public final long windowStartSec;

	public BuyLimitUsage(long unitsBought, long windowStartSec)
	{
		this.unitsBought = unitsBought;
		this.windowStartSec = windowStartSec;
	}

	/**
	 * Buy limit left now. Null limit means no limit cap (returns null). A window that has
	 * run its 4 hours restores the full limit; no usage on record means the full limit.
	 */
	public static Long limitLeft(Long limit, BuyLimitUsage usage, long nowSec)
	{
		if (limit == null)
		{
			return null;
		}
		if (usage == null || nowSec - usage.windowStartSec >= EngineDefaults.BUY_LIMIT_WINDOW_SECONDS)
		{
			return limit;
		}
		return Math.max(0L, limit - usage.unitsBought);
	}
}
