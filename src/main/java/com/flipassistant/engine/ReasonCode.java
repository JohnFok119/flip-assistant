package com.flipassistant.engine;

/** Why an item was skipped (filter codes) or why a suggestion was made (decision codes). */
public enum ReasonCode
{
	// Filter codes (an item skipped)
	BLOCKED_ITEM,
	MEMBERS_ITEM_F2P_ONLY,
	/** A bond cannot be sold on after it is bought, so it is never a flip. */
	NOT_RESELLABLE,
	NO_PRICE_DATA,
	STALE_PRICE,
	LOW_VOLUME,
	PUMP_GUARD,
	/** A thin item whose latest price is more than 5% off its hourly average: a spike, so the spread is noise. */
	THIN_PRICE_SPIKE,
	/** A price spike or a thin market: huge margin on tiny 5m volume, a high far above the 1h average, or a 5m side with no prints. */
	SPIKE_OR_THIN,
	NON_POSITIVE_MARGIN,
	BUY_LIMIT_REACHED,
	QUANTITY_TOO_SMALL,
	BELOW_MIN_PROFIT,
	/** Margin below your minimum %. */
	BELOW_MIN_MARGIN,
	/** You already have enough money in this item (held units plus open buys fill its share of your capital). */
	ITEM_CAP_REACHED,
	CYCLE_TOO_LONG,
	/** Guard G1: net margin % is below SAFETY_K x the 5m price noise. */
	GUARD_SAFETY_BUFFER,
	/** Guard G3: the 7 day price trend is below TREND_SKIP_PCT. */
	GUARD_TREND_DOWN,
	/** Guard G4: the price sits on the alch floor while the nature rune is rising. */
	GUARD_ALCH_FLOOR,
	/** Guard G7: the bundled stats say this item rarely fills within the cycle (p_1h for Quick, p_8h for Swing) below WAIT_MIN_P. */
	GUARD_FILL_ODDS,
	/** Long horizon: needs p_24h >= WAIT_MIN_P from the bundled wait stats (and a median fill time); the item has none or a low one. */
	WAIT_STATS_LOW_FILL,

	// Decision codes
	/** Guard G5: a sell re-price kept at the old price because the new one is below cost. */
	GUARD_NO_REPRICE_BELOW_COST,
	COLLECT_READY,
	COLLECT_FREE_SLOT,
	COLLECT_FOR_SELL,
	COLLECT_FOR_FUNDS,
	STOP_LOSS,
	/** Held units are below cost: listed at break-even and kept there while the recovery window lasts. */
	HOLD_FOR_BREAK_EVEN,
	/** Held units cut at the dump price because it fell to 3x the stop-loss or more below cost. */
	CUT_LOSS_DEEP_DROP,
	/** Held units cut at the dump price because the recovery window passed. */
	CUT_LOSS_WINDOW_OVER,
	ABORT_FAILS_FILTERS,
	OFFER_WAITING_TOO_LONG,
	SELL_HELD,
	BEST_CANDIDATE,
	NOTHING_TO_DO,
	/** WAIT: something is worth doing but every slot beyond the reserved ones is busy. */
	WAIT_NO_FREE_SLOT,
	/** WAIT: sell-only mode is on and nothing is held to sell. */
	WAIT_SELL_ONLY
}
