package com.flipassistant.engine;

/** Every numeric default of the version-1 formula engine lives here. */
public final class EngineDefaults
{
	private EngineDefaults()
	{
	}

	/** Gp added to the instant-sell price (buy) and taken off the instant-buy price (sell). */
	public static final long PRICE_OFFSET_GP = 1; // PLACEHOLDER: tune from suggestion log

	/** Share of the thinner side's hourly volume we may take as our quantity. */
	public static final double VOLUME_SHARE = 0.10; // PLACEHOLDER: tune from suggestion log

	/** Hours of volume the quantity cap looks at, Quick horizon. */
	public static final double HORIZON_HOURS_QUICK = 1; // PLACEHOLDER: tune from suggestion log
	/** Hours of volume the quantity cap looks at, Swing horizon. */
	public static final double HORIZON_HOURS_SWING = 4; // PLACEHOLDER: tune from suggestion log
	/** Hours of volume the quantity cap looks at, Long horizon. */
	public static final double HORIZON_HOURS_LONG = 24; // PLACEHOLDER: tune from suggestion log

	/** Share of one side's hourly volume our own offer is assumed to capture. */
	public static final double FILL_CAPTURE_SHARE = 0.25; // PLACEHOLDER: tune from suggestion log

	/** Longest buy-fill plus sell-fill time allowed, Quick horizon (hours). */
	public static final double MAX_CYCLE_HOURS_QUICK = 1; // PLACEHOLDER: tune from suggestion log
	/** Longest buy-fill plus sell-fill time allowed, Swing horizon (hours). */
	public static final double MAX_CYCLE_HOURS_SWING = 8; // PLACEHOLDER: tune from suggestion log
	/** Longest typical fill time allowed, Long horizon (hours). */
	public static final double MAX_CYCLE_HOURS_LONG = 24; // PLACEHOLDER: tune from suggestion log

	/** Confidence is full at or below this price age (seconds). */
	public static final long FRESH_FULL_SECONDS = 5 * 60; // PLACEHOLDER: tune from suggestion log
	/** Confidence freshness reaches 0 at this price age (seconds). */
	public static final long FRESH_ZERO_SECONDS = 10 * 60; // PLACEHOLDER: tune from suggestion log
	/** volumeFactor = min(1, thinnerSideHourlyVolume / (this * qty)). */
	public static final double VOLUME_FACTOR_MULTIPLE = 4; // PLACEHOLDER: tune from suggestion log

	/** Swing and Long: how long after the last buy fill a sell holds out for the usual or the aimed-for price: 8 hours. */
	public static final long PATIENCE_SECONDS_SWING = 8 * 3600;
	/** Quick: how long a sell that would be a loss holds out for the usual price: 24 hours. */
	public static final long PATIENCE_SECONDS_QUICK = 24 * 3600;

	/** Auto minimum predicted profit, as a fraction of total capital. */
	public static final double MIN_PROFIT_AUTO_FRACTION = 0.002; // PLACEHOLDER: tune from suggestion log

	/** Auto minimum predicted profit is never more than this (gp): a higher one leaves big bankrolls only the wild spreads. */
	public static final long MIN_PROFIT_AUTO_MAX = 50_000;

	/** Liquidity reaches 1 at this thinner-side hourly volume (units/hour); log scale below it. */
	public static final long LIQUIDITY_FULL_VOLUME = 1000; // PLACEHOLDER: tune from suggestion log
	/** Stability reaches 0 when a latest price is this fraction away from its 1h average. */
	public static final double STABILITY_ZERO_DEVIATION = 0.10; // PLACEHOLDER: tune from suggestion log
	/** Spread (high-low over low) up to this fraction costs no confidence. */
	public static final double SPREAD_OK_FRACTION = 0.03; // PLACEHOLDER: tune from suggestion log
	/** Each this much spread beyond SPREAD_OK_FRACTION halves the spread factor. */
	public static final double SPREAD_HALF_EXTRA = 0.10; // PLACEHOLDER: tune from suggestion log
	/** Confidence never exceeds this until a fitted model exists. */
	public static final double CONFIDENCE_MAX = 0.95; // PLACEHOLDER: tune from suggestion log

	/** A latest price older than this (seconds) makes the item skipped. */
	public static final long MAX_PRICE_AGE_SECONDS = 10 * 60; // PLACEHOLDER: tune from suggestion log

	/** No buy on 1h averages whose hour started longer ago than this (seconds). The Wiki's newest is normally 2 to 3 h old. */
	public static final long MAX_AVERAGE_AGE_SECONDS = 5 * 3600;
	/** The pump guard's day-old price must be from an hour that started this long ago (seconds), at least and at most. */
	public static final long DAY_AGO_MIN_SECONDS = 20 * 3600;
	public static final long DAY_AGO_MAX_SECONDS = 30 * 3600;

	/** Minimum thinner-side hourly volume (units/hour) per risk level. */
	public static final long MIN_HOURLY_VOLUME_LOW = 50; // PLACEHOLDER: tune from suggestion log
	public static final long MIN_HOURLY_VOLUME_MEDIUM = 20; // PLACEHOLDER: tune from suggestion log
	public static final long MIN_HOURLY_VOLUME_HIGH = 5; // PLACEHOLDER: tune from suggestion log

	/** Pump guard: items with thinner-side hourly volume below this count as thin. */
	public static final long PUMP_THIN_VOLUME = 50; // PLACEHOLDER: tune from suggestion log
	/** Pump guard: skip a thin item when latest high is at least this multiple of the price 24h ago. */
	public static final double PUMP_RATIO = 1.20; // PLACEHOLDER: tune from suggestion log

	/**
	 * Thin items: thinner-side hourly volume below this (units/hour). They are skipped on a recent price spike, priced
	 * from the 1h averages only, held to Swing's cycle limit, and capped at THIN_MAX_SHARE of total capital.
	 */
	public static final long THIN_VOLUME = 50; // PLACEHOLDER: tune from suggestion log
	/** Thin items: skip when either latest price is more than this fraction away from its own 1h average. */
	public static final double THIN_SPIKE_FRACTION = 0.05; // PLACEHOLDER: tune from suggestion log
	/** Thin items: max share of total capital in one item (the risk level's own share applies if lower). */
	public static final double THIN_MAX_SHARE = 0.10; // PLACEHOLDER: tune from suggestion log

	/** No stop-loss within this long (seconds) of the last buy fill, Quick horizon, unless the drop is a big one. */
	public static final long STOP_LOSS_GRACE_SECONDS_QUICK = 900; // PLACEHOLDER: tune from suggestion log
	/** No stop-loss within this long (seconds) of the last buy fill, Swing horizon, unless the drop is a big one. */
	public static final long STOP_LOSS_GRACE_SECONDS_SWING = 3600; // PLACEHOLDER: tune from suggestion log
	/** Inside the grace period a confirmed drop of at least this multiple of the stop-loss % still fires. */
	public static final double STOP_LOSS_GRACE_BREAK_MULTIPLE = 2; // PLACEHOLDER: tune from suggestion log

	/** A 5m bucket older than this (seconds) is not used to confirm a price move. */
	public static final long FIVE_MIN_MAX_AGE_SECONDS = 900; // PLACEHOLDER: tune from suggestion log
	/** A buy offer is not aborted on a margin loss before it has rested this long (seconds), Quick horizon: 10 minutes. */
	public static final long ABORT_MIN_WAIT_SECONDS_QUICK = 600; // PLACEHOLDER: tune from suggestion log
	/** A buy offer is not aborted on a margin loss before it has rested this long (seconds), Swing horizon: 1 hour. */
	public static final long ABORT_MIN_WAIT_SECONDS_SWING = 3600; // PLACEHOLDER: tune from suggestion log
	/** Long: least wait before a buy is aborted on a confirmed lost margin (seconds). */
	public static final long ABORT_MIN_WAIT_SECONDS_LONG = 4 * 3600; // PLACEHOLDER: tune at the C6 review

	/** A buy is cancelled when the market buy price is this fraction above its bid and no profitable raise exists (5%). */
	public static final double BUY_RAN_AWAY_FRACTION = 0.05;
	/** ... once the offer has rested this long (seconds): Swing 30 minutes. */
	public static final long BUY_RAN_AWAY_WAIT_SECONDS_SWING = 30 * 60;
	/** Long: wait before a buy the market ran away from is cancelled (seconds). */
	public static final long BUY_RAN_AWAY_WAIT_SECONDS_LONG = 4 * 3600; // PLACEHOLDER: tune at the C6 review
	/** A buy whose profit at its bid fell under the minimum profit is cancelled once it has rested this long: Swing 1 hour. */
	public static final long BUY_MARGIN_GONE_WAIT_SECONDS_SWING = 3600;
	/** Long: wait before a buy whose profit at its bid is gone is cancelled (seconds). */
	public static final long BUY_MARGIN_GONE_WAIT_SECONDS_LONG = 8 * 3600; // PLACEHOLDER: tune at the C6 review
	/** Once an ABORT was shown for a buy it stays this long (seconds, 10 minutes) unless profit clearly returns. */
	public static final long ABORT_HOLD_SECONDS = 10 * 60;
	/** Profit "clearly returned": at least this multiple of the minimum profit (1.5x) and the minimum plus 1 gp per unit. */
	public static final double ABORT_RELEASE_PROFIT_MULTIPLE = 1.5;

	/** Held units below cost are kept at break-even for this long (seconds, 48 hours) from the holding's first buy fill. */
	public static final long HOLD_RECOVERY_SECONDS = 48 * 60 * 60;
	/** Held units are cut at the dump price once it is below buy x (1 - this x stop-loss). */
	public static final double DEEP_CUT_MULTIPLE = 3;

	/** A buy is skipped when its implied margin is above this fraction of the buy price and the 5m volume is thin. */
	public static final double SPIKE_MARGIN_FRACTION = 0.5;
	/** ... thin meaning the thinner side of the latest 5m bucket traded fewer units than this. */
	public static final long SPIKE_MIN_5M_VOLUME = 5; // PLACEHOLDER: tune from suggestion log
	/** A buy is skipped when the latest high is above this multiple of the 1h average high. */
	public static final double SPIKE_HIGH_VS_1H = 1.3;

	/** Max share of cash in one item per risk level. */
	public static final double RISK_MAX_SHARE_LOW = 0.10;
	public static final double RISK_MAX_SHARE_MEDIUM = 0.20;
	public static final double RISK_MAX_SHARE_HIGH = 0.35;

	/** Stop-loss, as a fraction below the buy price, per risk level. */
	public static final double STOP_LOSS_LOW = 0.03;
	public static final double STOP_LOSS_MEDIUM = 0.05;
	public static final double STOP_LOSS_HIGH = 0.08;

	/** An offer waiting at least this multiple of its expected fill time (and the minimum wait) may be re-priced. */
	public static final double REPRICE_MULTIPLE = 2; // PLACEHOLDER: tune from suggestion log

	/** A held item is sold for at least its average buy price plus this much per item after tax, except on a stop-loss. */
	public static final long MIN_SELL_PROFIT_GP = 1; // PLACEHOLDER: tune from suggestion log

	/** An offer is not re-priced before it has waited this long (seconds), Quick horizon: 5 minutes. */
	public static final long MIN_REPRICE_WAIT_SECONDS_QUICK = 5 * 60; // PLACEHOLDER: tune from suggestion log
	/** An offer is not re-priced before it has waited this long (seconds), Swing horizon: 30 minutes. */
	public static final long MIN_REPRICE_WAIT_SECONDS_SWING = 30 * 60; // PLACEHOLDER: tune from suggestion log
	/** Long: least wait before an offer is re-priced (seconds). */
	public static final long MIN_REPRICE_WAIT_SECONDS_LONG = 4 * 3600; // PLACEHOLDER: tune at the C6 review

	/** Buy-limit window length (seconds): 4 hours. */
	public static final long BUY_LIMIT_WINDOW_SECONDS = 4 * 60 * 60;

	/** A skipped BUY item is left out of BUY candidates for this long (seconds): 15 minutes. */
	public static final long SKIP_COOLDOWN_SECONDS = 900; // PLACEHOLDER: tune from suggestion log

	/** G1: block when the net margin % is below this many times the 5m price noise. Starting threshold, tuned at C6. */
	public static final double SAFETY_K = 1.0;

	/** G2: net margin % at which the full size is kept. Starting threshold, tuned at C6. */
	public static final double SIZE_TARGET_MARGIN_PCT = 3.0;

	/** G2: smallest share of the full size a thin margin shrinks to. Starting threshold, tuned at C6. */
	public static final double SIZE_MIN_FACTOR = 0.25;

	/** G3: block when the 7 day price trend % is below this. Starting threshold, tuned at C6. */
	public static final double TREND_SKIP_PCT = -8.0;

	/** G4: how far above the alch floor (high alch minus nature rune cost) still counts as on the floor. Tuned at C6. */
	public static final double FLOOR_BAND = 0.03;

	/** G4: nature rune 7 day trend % above which the alch floor is rising. Starting threshold, tuned at C6. */
	public static final double NATURE_RISE_PCT = 3.0;

	/** G6: a buy price more than this share above the GE guide price gets a warning. Starting threshold, tuned at C6. */
	public static final double GUIDE_GAP = 0.05;

	/** Item id of the nature rune, used by G4 and the alch tools. */
	public static final int NATURE_RUNE_ITEM_ID = 561;

	/** Item id of the Old school bond: a bought one is untradeable, and making it tradeable again costs 10% of its value. */
	public static final int BOND_ITEM_ID = 13190;

	/** Grand Exchange slots for members. */
	public static final int TOTAL_SLOTS = 8;

	/** Worth the wait: an item needs at least this many judged starts in wait_stats.json to be used. */
	public static final int WAIT_MIN_SAMPLES = 500; // PLACEHOLDER: tune from suggestion log
	/** Worth the wait: smallest share of starts that must fill within the horizon. */
	public static final double WAIT_MIN_P = 0.6; // PLACEHOLDER: tune from suggestion log
}
