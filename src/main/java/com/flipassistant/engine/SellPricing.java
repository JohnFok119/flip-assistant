package com.flipassistant.engine;

/**
 * What to list a sell at. A dip right after a buy is usually short, so the seller holds out for a while for the item's
 * usual price before following the market down. Chosen on replayed market history: tasks/engine-replay/PLAN.md.
 */
final class SellPricing
{
	private SellPricing()
	{
	}

	/**
	 * The listing price, never under the floor (break-even). While the patience window after the last buy fill lasts:
	 * Swing and Long take the highest of the market price, the usual high and the price aimed for at the buy;
	 * Quick takes the usual high only when the market price would be a loss. After it, or when the buy time or the
	 * usual high is unknown, the market price or the floor.
	 *
	 * @param market the horizon's market sell price; 0 when selling at the market is already known to be a loss
	 * @param target the sell price aimed for when the units were bought, 0 = unknown
	 */
	static long list(ItemMarket m, Horizon h, long market, long floor, long target, long lastBuyFillSec, long nowSec)
	{
		long base = Math.max(market, floor);
		long patience = h == Horizon.QUICK ? EngineDefaults.PATIENCE_SECONDS_QUICK : EngineDefaults.PATIENCE_SECONDS_SWING;
		if (lastBuyFillSec <= 0 || nowSec - lastBuyFillSec > patience)
		{
			return base;
		}
		long usual = m.usualHigh() == null ? 0 : m.usualHigh() - EngineDefaults.PRICE_OFFSET_GP;
		if (h == Horizon.QUICK)
		{
			return market < floor ? Math.max(base, usual) : base;
		}
		return Math.max(base, Math.max(usual, target));
	}

	/** The price a loss is cut at: the market sell price, so the spread is not given away on top of the loss. */
	static long cut(ItemMarket m, Horizon h, long dumpPrice)
	{
		Long market = ItemEvaluator.sellPrice(m, h);
		return market == null ? dumpPrice : Math.max(dumpPrice, market);
	}
}
