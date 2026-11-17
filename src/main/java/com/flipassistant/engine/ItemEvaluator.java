package com.flipassistant.engine;

/** Prices, sizing, fill time, score and filters for one item. Pure functions. */
public final class ItemEvaluator
{
	private ItemEvaluator()
	{
	}

	private static final double EPS = 1e-9;

	/**
	 * Buy price for the horizon, or null when the needed price is missing.
	 * Quick: the reference is the higher of the latest low and the 1h average low (a dip below the hour's
	 * average is not trusted), then plus the offset. Swing: the 1h average low plus the offset.
	 */
	public static Long buyPrice(ItemMarket m, Horizon h)
	{
		Long base;
		if (isThin(m) && m.avgLow1h != null)
		{
			base = m.avgLow1h; // a thin item is priced from the hourly average only, even under Quick
		}
		else if (h == Horizon.QUICK)
		{
			base = m.latestLow;
			if (base != null && m.avgLow1h != null)
			{
				base = Math.max(base, m.avgLow1h);
			}
		}
		else
		{
			base = m.avgLow1h;
		}
		return base == null ? null : base + EngineDefaults.PRICE_OFFSET_GP;
	}

	/**
	 * Sell price for the horizon, or null when the needed price is missing.
	 * Quick: the reference is the lower of the latest high and the 1h average high (a spike above the hour's
	 * average is not trusted), then minus the offset. Swing: the 1h average high minus the offset.
	 */
	public static Long sellPrice(ItemMarket m, Horizon h)
	{
		Long base;
		if (isThin(m) && m.avgHigh1h != null)
		{
			base = m.avgHigh1h; // a thin item is priced from the hourly average only, even under Quick
		}
		else if (h == Horizon.QUICK)
		{
			base = m.latestHigh;
			if (base != null && m.avgHigh5m != null && m.bucket5mStartSec > 0 && base < m.avgHigh5m)
			{
				// a single low print the 5m average does not confirm is ignored; the poller keeps the bucket
				// current, so a bucket that exists counts as fresh here (sellPrice has no clock)
				base = m.avgHigh5m;
			}
			if (base != null && m.avgHigh1h != null)
			{
				base = Math.min(base, m.avgHigh1h);
			}
		}
		else
		{
			base = m.avgHigh1h;
		}
		return base == null ? null : base - EngineDefaults.PRICE_OFFSET_GP;
	}

	/** Age in seconds of the older of the latest high and low prices. */
	static long priceAgeSec(ItemMarket m, long nowSec)
	{
		return Math.max(nowSec - m.latestHighTimeSec, nowSec - m.latestLowTimeSec);
	}

	/** 1 when both latest prices are at most 5 min old, falling linearly to 0 at 10 min. */
	static double freshness(ItemMarket m, long nowSec)
	{
		long age = priceAgeSec(m, nowSec);
		if (age <= EngineDefaults.FRESH_FULL_SECONDS)
		{
			return 1.0;
		}
		if (age >= EngineDefaults.FRESH_ZERO_SECONDS)
		{
			return 0.0;
		}
		return (double) (EngineDefaults.FRESH_ZERO_SECONDS - age)
			/ (EngineDefaults.FRESH_ZERO_SECONDS - EngineDefaults.FRESH_FULL_SECONDS);
	}

	/**
	 * Confidence in 0..CONFIDENCE_MAX, the product of five parts: freshness (price age), volumeFactor (our quantity
	 * against the thinner side's volume), liquidity (log scale of that volume), stability (latest prices against their
	 * 1h averages) and spreadFactor (wide spreads cost confidence).
	 */
	static double confidence(ItemMarket m, long nowSec, long quantity)
	{
		double volumeFactor = quantity <= 0 ? 0.0
			: Math.min(1.0, m.thinnerSideHourlyVolume() / (EngineDefaults.VOLUME_FACTOR_MULTIPLE * quantity));
		double raw = freshness(m, nowSec) * volumeFactor * liquidity(m) * stability(m) * spreadFactor(m);
		return Math.min(EngineDefaults.CONFIDENCE_MAX, raw);
	}

	private static double liquidity(ItemMarket m)
	{
		double thinner = m.thinnerSideHourlyVolume();
		if (thinner <= 0)
		{
			return 0.0;
		}
		return Math.min(1.0, Math.log10(thinner + 1) / Math.log10(EngineDefaults.LIQUIDITY_FULL_VOLUME + 1));
	}

	private static double stability(ItemMarket m)
	{
		if (m.latestLow == null || m.latestHigh == null || m.avgLow1h == null || m.avgHigh1h == null
			|| m.avgLow1h <= 0 || m.avgHigh1h <= 0)
		{
			return 0.5;
		}
		double devLow = Math.abs((double) (m.latestLow - m.avgLow1h)) / m.avgLow1h;
		double devHigh = Math.abs((double) (m.latestHigh - m.avgHigh1h)) / m.avgHigh1h;
		double dev = Math.max(devLow, devHigh);
		return 1.0 - Math.min(1.0, dev / EngineDefaults.STABILITY_ZERO_DEVIATION);
	}

	private static double spreadFactor(ItemMarket m)
	{
		if (m.latestLow == null || m.latestHigh == null || m.latestLow <= 0)
		{
			return 0.5;
		}
		double spread = (double) (m.latestHigh - m.latestLow) / m.latestLow;
		return 1.0 / (1.0 + Math.max(0.0, spread - EngineDefaults.SPREAD_OK_FRACTION) / EngineDefaults.SPREAD_HALF_EXTRA);
	}

	/**
	 * The filters that do not depend on sizing: blocked, F2P-only, missing prices, stale prices,
	 * volume minimum, pump guard. Null when the item passes them.
	 */
	public static ReasonCode itemRejection(ItemMarket m, long nowSec, Settings s)
	{
		if (s.blockedItemIds.contains(m.itemId))
		{
			return ReasonCode.BLOCKED_ITEM;
		}
		if ((s.f2pOnly || s.f2pWorld) && m.members)
		{
			return ReasonCode.MEMBERS_ITEM_F2P_ONLY;
		}
		if (m.latestHigh == null || m.latestLow == null
			|| buyPrice(m, s.horizon) == null || sellPrice(m, s.horizon) == null)
		{
			return ReasonCode.NO_PRICE_DATA;
		}
		if (priceAgeSec(m, nowSec) > EngineDefaults.MAX_PRICE_AGE_SECONDS)
		{
			return ReasonCode.STALE_PRICE;
		}
		long thinner = m.thinnerSideHourlyVolume();
		if (thinner < s.minHourlyVolume)
		{
			return ReasonCode.LOW_VOLUME;
		}
		if (m.price24hAgo != null && thinner < EngineDefaults.PUMP_THIN_VOLUME
			&& m.latestHigh >= EngineDefaults.PUMP_RATIO * m.price24hAgo)
		{
			return ReasonCode.PUMP_GUARD;
		}
		if (isThin(m) && hasRecentSpike(m))
		{
			return ReasonCode.THIN_PRICE_SPIKE;
		}
		if (isSpikeOrThin(m, s.horizon))
		{
			return ReasonCode.SPIKE_OR_THIN;
		}
		return null;
	}

	/**
	 * A buy on a spike or a thin market: (a) an implied margin above SPIKE_MARGIN_FRACTION of the buy price while the
	 * thinner side of the latest 5m bucket traded under SPIKE_MIN_5M_VOLUME units, (c) a latest high above
	 * SPIKE_HIGH_VS_1H times the 1h average high, or (d) a latest 5m bucket where the low or high side has no prints.
	 * Confidence is deliberately not a rule: in the live logs it did not tell winning buys from the losing one.
	 * Without a 5m bucket, (a) and (d) do not apply: that is unknown, not thin.
	 */
	static boolean isSpikeOrThin(ItemMarket m, Horizon h)
	{
		if (m.latestHigh != null && m.avgHigh1h != null && m.avgHigh1h > 0
			&& m.latestHigh > EngineDefaults.SPIKE_HIGH_VS_1H * m.avgHigh1h)
		{
			return true;
		}
		if (m.bucket5mStartSec <= 0)
		{
			return false;
		}
		if (m.avgLow5m == null || m.avgHigh5m == null)
		{
			return true;
		}
		Long buy = buyPrice(m, h);
		Long sell = sellPrice(m, h);
		return buy != null && sell != null && buy > 0
			&& (double) (sell - buy) / buy > EngineDefaults.SPIKE_MARGIN_FRACTION
			&& Math.min(m.highPriceVolume5m, m.lowPriceVolume5m) < EngineDefaults.SPIKE_MIN_5M_VOLUME;
	}

	/** A thin item: the thinner side trades under THIN_VOLUME units an hour. */
	static boolean isThin(ItemMarket m)
	{
		return m.thinnerSideHourlyVolume() < EngineDefaults.THIN_VOLUME;
	}

	/**
	 * True when either latest price is more than THIN_SPIKE_FRACTION away from its own 1h average, or an average
	 * is missing (the thin item cannot then be priced from the averages). A recent spike makes the spread noise.
	 */
	static boolean hasRecentSpike(ItemMarket m)
	{
		if (m.latestLow == null || m.latestHigh == null || m.avgLow1h == null || m.avgHigh1h == null
			|| m.avgLow1h <= 0 || m.avgHigh1h <= 0)
		{
			return true;
		}
		return (double) Math.abs(m.latestLow - m.avgLow1h) / m.avgLow1h > EngineDefaults.THIN_SPIKE_FRACTION
			|| (double) Math.abs(m.latestHigh - m.avgHigh1h) / m.avgHigh1h > EngineDefaults.THIN_SPIKE_FRACTION;
	}

	/** True when price is more than the given fraction (in basis points) below the buy price. */
	private static boolean fellBelow(long price, long buyPrice, long bps)
	{
		return price * 10_000 < buyPrice * (10_000 - bps);
	}

	/**
	 * The stop-loss sell price for units bought at buyPrice, or null when no stop-loss applies. It needs evidence
	 * from after the last buy fill (lastBuyFillSec, 0 = unknown):
	 * (a) a latest low print newer than the fill that is below the threshold, and
	 * (b) the latest completed 5m bucket, started after the fill, also averaged below the threshold.
	 * Within the grace period of the fill, only a confirmed drop of at least twice the stop-loss % fires.
	 * The price is that 5m average low plus the offset, never a single print. The two-separate-prints form of (b)
	 * needs a price history the engine does not get, so only the 5m bucket rule is used.
	 */
	public static Long stopLossPrice(ItemMarket m, long buyPrice, long lastBuyFillSec, long nowSec, Settings s)
	{
		if (m.latestLow == null || m.avgLow5m == null)
		{
			return null;
		}
		long bps = Math.round(s.stopLoss * 10_000);
		if (m.latestLowTimeSec <= lastBuyFillSec || !fellBelow(m.latestLow, buyPrice, bps))
		{
			return null;
		}
		if (m.bucket5mStartSec <= lastBuyFillSec || !fellBelow(m.avgLow5m, buyPrice, bps))
		{
			return null;
		}
		long graceSec = s.horizon.isSwingLike()
			? EngineDefaults.STOP_LOSS_GRACE_SECONDS_SWING : EngineDefaults.STOP_LOSS_GRACE_SECONDS_QUICK;
		if (lastBuyFillSec > 0 && nowSec - lastBuyFillSec < graceSec
			&& !fellBelow(m.avgLow5m, buyPrice, Math.round(bps * EngineDefaults.STOP_LOSS_GRACE_BREAK_MULTIPLE)))
		{
			return null;
		}
		return m.avgLow5m + EngineDefaults.PRICE_OFFSET_GP;
	}

	/** True when the latest completed 5m bucket exists and is at most FIVE_MIN_MAX_AGE_SECONDS old. */
	public static boolean fiveMinFresh(ItemMarket m, long nowSec)
	{
		return m.bucket5mStartSec > 0 && nowSec - m.bucket5mStartSec <= EngineDefaults.FIVE_MIN_MAX_AGE_SECONDS;
	}

	/**
	 * Sell price the 5m average confirms, after tax per item: avgHigh5m - offset less tax. Null when the 5m data is
	 * missing or stale.
	 */
	static Long fiveMinSellAfterTax(ItemMarket m, long nowSec)
	{
		if (!fiveMinFresh(m, nowSec) || m.avgHigh5m == null || m.avgLow5m == null)
		{
			return null;
		}
		long sell = m.avgHigh5m - EngineDefaults.PRICE_OFFSET_GP;
		return sell - GeTax.tax(sell, m.itemId);
	}

	/** True when the 5m averages (sell at avgHigh5m-1, buy at avgLow5m+1, after tax) leave no margin; false when unknown. */
	static boolean fiveMinNoMargin(ItemMarket m, long nowSec)
	{
		Long net = fiveMinSellAfterTax(m, nowSec);
		return net != null && net - (m.avgLow5m + EngineDefaults.PRICE_OFFSET_GP) <= 0;
	}

	/** Net margin per item at the horizon's suggested prices; only valid when prices exist. */
	public static long netMargin(ItemMarket m, Horizon h)
	{
		long buy = buyPrice(m, h);
		long sell = sellPrice(m, h);
		return sell - buy - GeTax.tax(sell, m.itemId);
	}

	/**
	 * Expected hours for our own offer to fill: quantity / (capture share x that side's hourly volume).
	 * A buy fills from the low-price volume, a sell from the high-price volume. Returns 0 when the
	 * volume or the quantity is zero (unknown). Same formula {@link #evaluate} uses.
	 */
	public static double fillHours(ItemMarket m, boolean buy, long quantity)
	{
		long volume = buy ? m.lowPriceVolume1h : m.highPriceVolume1h;
		if (volume <= 0 || quantity <= 0)
		{
			return 0.0;
		}
		return quantity / (EngineDefaults.FILL_CAPTURE_SHARE * volume);
	}

	/**
	 * The fill chance G7 reads: p_1h for Quick, p_8h for Swing. Null when the item has no stat; null for Long, which has
	 * its own rule (p_24h in {@link #evaluate}).
	 */
	public static Double fillOdds(WaitStats.WaitStat stat, Horizon h)
	{
		if (stat == null || h == Horizon.LONG)
		{
			return null;
		}
		return h == Horizon.QUICK ? stat.p1h : stat.p8h;
	}

	/** Quick requires cycle <= 1 h, Swing <= 8 h, Long <= 24 h. */
	static ReasonCode cycleRejection(double cycleHours, Horizon h)
	{
		return cycleHours > h.maxCycleHours ? ReasonCode.CYCLE_TOO_LONG : null;
	}

	/** Full evaluation of an item as a new flip, when the cash is all the capital there is. */
	public static Candidate evaluate(ItemMarket m, long nowSec, long cash, BuyLimitUsage usage, Settings s)
	{
		return evaluate(m, nowSec, cash, cash, usage, s);
	}

	/**
	 * Full evaluation of an item as a new flip. The money cap is floor(min(totalCapital x maxShare, cash) / buy):
	 * the per-item share comes from the total capital, never more than the cash available to spend.
	 */
	public static Candidate evaluate(ItemMarket m, long nowSec, long cash, long totalCapital, BuyLimitUsage usage,
		Settings s)
	{
		return evaluate(m, nowSec, cash, totalCapital, 0L, usage, s);
	}

	/**
	 * Same, where exposure is the gp already in this item (held units at cost plus gp still committed in open buys).
	 * It counts against the per-item share: budget = min(totalCapital x share - exposure, cash).
	 */
	public static Candidate evaluate(ItemMarket m, long nowSec, long cash, long totalCapital, long exposure,
		BuyLimitUsage usage, Settings s)
	{
		return evaluate(m, nowSec, cash, totalCapital, exposure, usage, s, null);
	}

	/** Same, with the nature rune market for guard G4 (null = unknown, so G4 never blocks). */
	public static Candidate evaluate(ItemMarket m, long nowSec, long cash, long totalCapital, long exposure,
		BuyLimitUsage usage, Settings s, ItemMarket nature)
	{
		return evaluate(m, nowSec, cash, totalCapital, exposure, usage, s, nature, WaitStats.empty());
	}

	/**
	 * Same, with the bundled wait stats for the Long horizon and guard G7 (null or empty = no stats: Long rejects every
	 * item, G7 is UNKNOWN and never blocks).
	 */
	public static Candidate evaluate(ItemMarket m, long nowSec, long cash, long totalCapital, long exposure,
		BuyLimitUsage usage, Settings s, ItemMarket nature, WaitStats waitStats)
	{
		WaitStats.WaitStat stat = waitStats == null ? null : waitStats.get(m.itemId);
		ReasonCode itemRej = itemRejection(m, nowSec, s);
		Long buyOrNull = buyPrice(m, s.horizon);
		Long sellOrNull = sellPrice(m, s.horizon);
		// blocked and F2P-only are checked before prices, so a rejected item can still lack them
		if (itemRej == ReasonCode.NO_PRICE_DATA || buyOrNull == null || sellOrNull == null)
		{
			return new Candidate(m.itemId, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
				itemRej != null ? itemRej : ReasonCode.NO_PRICE_DATA);
		}
		long buy = buyOrNull;
		long sell = sellOrNull;
		long tax = GeTax.tax(sell, m.itemId);
		long margin = sell - buy - tax;
		double roi = buy > 0 ? (double) margin / buy : 0.0;
		if (itemRej != null)
		{
			return new Candidate(m.itemId, buy, sell, tax, margin, roi, 0, 0, 0, 0, 0, 0, itemRej);
		}
		if (margin <= 0 || buy <= 0)
		{
			return new Candidate(m.itemId, buy, sell, tax, margin, roi, 0, 0, 0, 0, 0, 0,
				ReasonCode.NON_POSITIVE_MARGIN);
		}

		Long limitLeft = BuyLimitUsage.limitLeft(m.buyLimit, usage, nowSec);
		if (limitLeft != null && limitLeft <= 0)
		{
			return new Candidate(m.itemId, buy, sell, tax, margin, roi, 0, 0, 0, 0, 0, 0,
				ReasonCode.BUY_LIMIT_REACHED);
		}

		// Long: only items whose bundled stats say they usually fill within 24 h, timed by their median fill hours.
		boolean isLong = s.horizon == Horizon.LONG;
		if (isLong && (stat == null || stat.p24h < EngineDefaults.WAIT_MIN_P
			|| stat.medianHours == null || stat.medianHours <= 0))
		{
			return new Candidate(m.itemId, buy, sell, tax, margin, roi, 0, 0, 0, 0, 0, 0,
				ReasonCode.WAIT_STATS_LOW_FILL);
		}

		long thinner = m.thinnerSideHourlyVolume();
		// A thin item that passed the spike check is allowed under Quick, but sized and timed like a Swing flip,
		// and never more than THIN_MAX_SHARE of the total capital.
		boolean thin = isThin(m);
		Horizon sizing = thin ? Horizon.SWING : s.horizon;
		double share = thin ? Math.min(s.maxShare, EngineDefaults.THIN_MAX_SHARE) : s.maxShare;
		double shareRoom = totalCapital * share - Math.max(0L, exposure);
		if (exposure > 0 && Math.floor(shareRoom / buy + EPS) < 1)
		{
			return new Candidate(m.itemId, buy, sell, tax, margin, roi, 0, 0, 0, 0, 0, 0,
				ReasonCode.ITEM_CAP_REACHED);
		}
		double budget = Math.min(shareRoom, (double) cash);
		long cashCap = (long) Math.floor(budget / buy + EPS);
		long volumeCap = (long) Math.floor(EngineDefaults.VOLUME_SHARE * thinner * sizing.horizonHours + EPS);
		long qty = Math.min(cashCap, volumeCap);
		if (limitLeft != null)
		{
			qty = Math.min(qty, limitLeft);
		}
		if (qty < 1)
		{
			return new Candidate(m.itemId, buy, sell, tax, margin, roi, 0, 0, 0, 0, 0, 0,
				ReasonCode.QUANTITY_TOO_SMALL);
		}
		double netMarginPct = roi * 100.0;
		if (s.guardModes.get(GuardModes.Guard.G2) == GuardMode.ON)
		{
			Guards.SizeResult size = Guards.g2SizeByMargin(netMarginPct);
			if (size.verdict == Guards.Verdict.RESIZE)
			{
				qty = Math.max(1L, (long) Math.floor(qty * size.factor + EPS));
			}
		}

		// Volumes are per hour; thinner >= minHourlyVolume >= 1 here, so both sides are > 0.
		// Long: the median hours from the stats stand for the whole cycle (kept in buyFill; sellFill is 0).
		double buyFill = isLong ? stat.medianHours : qty / (EngineDefaults.FILL_CAPTURE_SHARE * m.lowPriceVolume1h);
		double sellFill = isLong ? 0.0 : qty / (EngineDefaults.FILL_CAPTURE_SHARE * m.highPriceVolume1h);
		double cycle = buyFill + sellFill;
		double gpPerSlotHour = margin * (double) qty / cycle;
		double confidence = confidence(m, nowSec, qty);

		ReasonCode rej = null;
		if (margin * qty < s.minProfit)
		{
			rej = ReasonCode.BELOW_MIN_PROFIT;
		}
		else if (s.minMarginPercent > 0 && roi < s.minMarginPercent / 100.0)
		{
			rej = ReasonCode.BELOW_MIN_MARGIN;
		}
		else
		{
			// a thin Long item is sized like Swing but its median fill time is still held to the Long cap
			rej = cycleRejection(cycle, isLong ? Horizon.LONG : sizing);
		}
		if (rej == null && s.guardModes.get(GuardModes.Guard.G1) == GuardMode.ON && m.history != null
			&& Guards.g1SafetyBuffer(netMarginPct, m.history.spreadNoisePct) == Guards.Verdict.BLOCK)
		{
			rej = ReasonCode.GUARD_SAFETY_BUFFER;
		}
		if (rej == null && s.guardModes.get(GuardModes.Guard.G3) == GuardMode.ON && m.history != null
			&& Guards.g3Trend(m.history.trend7dPct) == Guards.Verdict.BLOCK)
		{
			rej = ReasonCode.GUARD_TREND_DOWN;
		}
		if (rej == null && s.guardModes.get(GuardModes.Guard.G4) == GuardMode.ON
			&& Guards.g4AlchFloor(buy, m.highAlch,
				nature == null || nature.history == null ? null : nature.history.instabuy5m,
				nature == null || nature.history == null ? null : nature.history.trend7dPct) == Guards.Verdict.BLOCK)
		{
			rej = ReasonCode.GUARD_ALCH_FLOOR;
		}
		if (rej == null && s.guardModes.get(GuardModes.Guard.G7) == GuardMode.ON
			&& Guards.g7FillOdds(fillOdds(stat, s.horizon)) == Guards.Verdict.BLOCK)
		{
			rej = ReasonCode.GUARD_FILL_ODDS;
		}
		return new Candidate(m.itemId, buy, sell, tax, margin, roi, qty, buyFill, sellFill, cycle,
			gpPerSlotHour, confidence, rej);
	}
}
