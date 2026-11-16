package com.flipassistant.engine;

/**
 * Engine guards as pure functions (no RuneLite, network or JSON). Mirror of the Python reference
 * pipeline/src/osrs_pipeline/guards.py; both run the shared fixture test/resources/guards/cases.json.
 * A missing input gives UNKNOWN, never BLOCK.
 */
public final class Guards
{
	private Guards()
	{
	}

	public enum Verdict
	{
		PASS, BLOCK, RESIZE, UNKNOWN, WARN;

		/** Lowercase name, as written to the suggestion log and the fixture. */
		public String label()
		{
			return name().toLowerCase();
		}
	}

	/** G2 result: the verdict and the size factor (null when unknown). */
	public static final class SizeResult
	{
		public final Verdict verdict;
		public final Double factor;

		SizeResult(Verdict verdict, Double factor)
		{
			this.verdict = verdict;
			this.factor = factor;
		}
	}

	/** G1: block when the net margin % is below SAFETY_K x the 5m price noise %. */
	public static Verdict g1SafetyBuffer(Double netMarginPct, Double spreadNoisePct)
	{
		if (netMarginPct == null || spreadNoisePct == null)
		{
			return Verdict.UNKNOWN;
		}
		return netMarginPct < EngineDefaults.SAFETY_K * spreadNoisePct ? Verdict.BLOCK : Verdict.PASS;
	}

	/** G3: block when the 7 day trend % is below TREND_SKIP_PCT. */
	public static Verdict g3Trend(Double trend7dPct)
	{
		if (trend7dPct == null)
		{
			return Verdict.UNKNOWN;
		}
		return trend7dPct < EngineDefaults.TREND_SKIP_PCT ? Verdict.BLOCK : Verdict.PASS;
	}

	/** G4: block when buy <= (high alch - nature instabuy) x (1 + FLOOR_BAND) and the nature rune trend > NATURE_RISE_PCT. */
	public static Verdict g4AlchFloor(Long buyPrice, Integer highAlch, Long natureInstabuy, Double natureTrend7dPct)
	{
		if (buyPrice == null || highAlch == null || natureInstabuy == null || natureTrend7dPct == null)
		{
			return Verdict.UNKNOWN;
		}
		boolean onFloor = buyPrice <= (highAlch - natureInstabuy) * (1 + EngineDefaults.FLOOR_BAND);
		return onFloor && natureTrend7dPct > EngineDefaults.NATURE_RISE_PCT ? Verdict.BLOCK : Verdict.PASS;
	}

	/** Sell re-pricing reasons G5 never blocks: cutting a loss is the point of them. */
	private static boolean g5Exempt(String reason)
	{
		String r = reason == null ? "" : reason.toLowerCase(java.util.Locale.ROOT);
		return r.equals("stop_loss") || r.equals("cut_loss_deep_drop") || r.equals("cut_loss_window_over");
	}

	/**
	 * G5: block a sell re-price whose price nets (after tax) less than avgBuy + MIN_SELL_PROFIT_GP, unless the
	 * reason is stop_loss, cut_loss_deep_drop or cut_loss_window_over (any case).
	 */
	public static Verdict g5NoRepriceBelowCost(Long newPrice, Long avgBuy, Integer itemId, String reason)
	{
		if (newPrice == null || avgBuy == null || itemId == null)
		{
			return Verdict.UNKNOWN;
		}
		if (g5Exempt(reason))
		{
			return Verdict.PASS;
		}
		long net = newPrice - GeTax.tax(newPrice, itemId);
		return net < avgBuy + EngineDefaults.MIN_SELL_PROFIT_GP ? Verdict.BLOCK : Verdict.PASS;
	}

	/** G6: warn when the buy price is more than GUIDE_GAP above the guide price. Never blocks. */
	public static Verdict g6GuidePrice(Long buyPrice, Long guidePrice)
	{
		if (buyPrice == null || guidePrice == null || guidePrice <= 0)
		{
			return Verdict.UNKNOWN;
		}
		return buyPrice > guidePrice * (1 + EngineDefaults.GUIDE_GAP) ? Verdict.WARN : Verdict.PASS;
	}

	/** G7: block when the historical fill chance for the cycle (p_1h Quick, p_8h Swing) is below WAIT_MIN_P. */
	public static Verdict g7FillOdds(Double p)
	{
		if (p == null)
		{
			return Verdict.UNKNOWN;
		}
		return p < EngineDefaults.WAIT_MIN_P ? Verdict.BLOCK : Verdict.PASS;
	}

	/** G2: factor = min(1, max(SIZE_MIN_FACTOR, margin / SIZE_TARGET_MARGIN_PCT)); RESIZE when below 1. */
	public static SizeResult g2SizeByMargin(Double netMarginPct)
	{
		if (netMarginPct == null)
		{
			return new SizeResult(Verdict.UNKNOWN, null);
		}
		double factor = Math.min(1.0, Math.max(EngineDefaults.SIZE_MIN_FACTOR,
			netMarginPct / EngineDefaults.SIZE_TARGET_MARGIN_PCT));
		return new SizeResult(factor < 1 ? Verdict.RESIZE : Verdict.PASS, factor);
	}
}
