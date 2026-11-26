package com.flipassistant.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Version-1 formula engine. Pure: no RuneLite, network or JSON types.
 * The account's held list must contain only units not already in a sell offer.
 */
public final class SuggestionEngine
{
	private SuggestionEngine()
	{
	}

	/**
	 * A margin-loss ABORT needs the 5m average to show no margin too, and the offer to have rested the minimum
	 * (skipped when the confirmed 5m sell after tax is below the offer price by more than twice the stop-loss).
	 */
	private static boolean marginAbortConfirmed(ItemMarket m, Slot s, long now, Settings settings)
	{
		if (!ItemEvaluator.fiveMinNoMargin(m, now))
		{
			return false;
		}
		long minRest = settings.horizon == Horizon.LONG ? EngineDefaults.ABORT_MIN_WAIT_SECONDS_LONG
			: settings.horizon.isSwingLike()
			? EngineDefaults.ABORT_MIN_WAIT_SECONDS_SWING : EngineDefaults.ABORT_MIN_WAIT_SECONDS_QUICK;
		if (now - s.placedTimeSec >= minRest)
		{
			return true;
		}
		long bps = Math.round(settings.stopLoss * 10_000 * EngineDefaults.STOP_LOSS_GRACE_BREAK_MULTIPLE);
		return ItemEvaluator.fiveMinSellAfterTax(m, now) * 10_000 < s.price * (10_000 - bps);
	}

	/** True when the dump price is below buy x (1 - DEEP_CUT_MULTIPLE x stop-loss). */
	private static boolean isDeepDrop(long dumpPrice, long buyPrice, Settings settings)
	{
		long bps = Math.round(settings.stopLoss * 10_000 * EngineDefaults.DEEP_CUT_MULTIPLE);
		return dumpPrice * 10_000 < buyPrice * (10_000 - bps);
	}

	/**
	 * True when the 48 h recovery window has passed. It starts at the first buy fill, or at the last buy fill when
	 * the first is unknown (0); when both are unknown it has not passed.
	 */
	private static boolean recoveryWindowOver(long firstBuyFillSec, long lastBuyFillSec, long now)
	{
		long start = firstBuyFillSec > 0 ? firstBuyFillSec : lastBuyFillSec;
		return start > 0 && now - start > EngineDefaults.HOLD_RECOVERY_SECONDS;
	}

	/** Profit of the unfilled part of a buy at the given bid, at the horizon's sell price, after GE tax. */
	private static Long profitAt(ItemMarket m, Horizon h, long bid, long remaining)
	{
		Long sellOrNull = ItemEvaluator.sellPrice(m, h);
		if (sellOrNull == null)
		{
			return null; // no sell price: no decision from the rules that need a profit
		}
		long sell = sellOrNull;
		return (sell - GeTax.tax(sell, m.itemId) - bid) * remaining;
	}

	/** True when the existing re-price waits hold for the offer (a buy or a sell). */
	private static boolean rePriceDue(Slot s, long now, Horizon h)
	{
		long minWaitSec = h == Horizon.LONG ? EngineDefaults.MIN_REPRICE_WAIT_SECONDS_LONG
			: h.isSwingLike()
			? EngineDefaults.MIN_REPRICE_WAIT_SECONDS_SWING : EngineDefaults.MIN_REPRICE_WAIT_SECONDS_QUICK;
		double neededSec = Math.max(EngineDefaults.REPRICE_MULTIPLE * s.expectedFillHours * 3600.0, minWaitSec);
		if (now - s.placedTimeSec < neededSec)
		{
			return false;
		}
		return !(s.lastFillSec > 0 && now - s.lastFillSec < minWaitSec);
	}

	/** R1: the price a buy would be raised to when it still earns at least the minimum profit there, else null. */
	private static Long profitableRaise(ItemMarket m, Slot s, Settings settings)
	{
		Horizon h = settings.horizon;
		Long newPrice = ItemEvaluator.buyPrice(m, h);
		if (newPrice == null || newPrice == s.price)
		{
			return null;
		}
		long remaining = s.quantity - s.filledQuantity;
		Long profit = profitAt(m, h, newPrice, remaining);
		return profit != null && profit >= Math.max(1, settings.minProfit) ? newPrice : null;
	}

	/** R2 and R3 (Swing only): cancel a buy the market ran away from, or whose profit at its bid is gone, without a 5m confirmation. */
	private static boolean marketMoveAbort(ItemMarket m, Slot s, long now, Settings settings)
	{
		Horizon h = settings.horizon;
		if (!h.isSwingLike())
		{
			return false; // Quick keeps the 5m-confirmed margin abort only
		}
		if (ItemEvaluator.priceAgeSec(m, now) > EngineDefaults.MAX_PRICE_AGE_SECONDS
			|| m.thinnerSideHourlyVolume() < settings.minHourlyVolume)
		{
			return false; // stale or thin data means "we don't know"
		}
		long rested = now - s.placedTimeSec;
		long remaining = s.quantity - s.filledQuantity;
		long ranAwayWait = h == Horizon.LONG ? EngineDefaults.BUY_RAN_AWAY_WAIT_SECONDS_LONG
			: EngineDefaults.BUY_RAN_AWAY_WAIT_SECONDS_SWING;
		long marginGoneWait = h == Horizon.LONG ? EngineDefaults.BUY_MARGIN_GONE_WAIT_SECONDS_LONG
			: EngineDefaults.BUY_MARGIN_GONE_WAIT_SECONDS_SWING;
		long bps = Math.round(EngineDefaults.BUY_RAN_AWAY_FRACTION * 10_000);
		Long marketBuy = ItemEvaluator.buyPrice(m, h);
		if (rested >= ranAwayWait && marketBuy != null && marketBuy * 10_000 >= s.price * (10_000 + bps)
			&& profitableRaise(m, s, settings) == null)
		{
			return true;
		}
		Long atBid = profitAt(m, h, s.price, remaining);
		return rested >= marginGoneWait && atBid != null && atBid < Math.max(1, settings.minProfit);
	}

	/** R4: profit at the bid (or at a valid raise price) is clearly back, so a held ABORT is dropped at once. */
	private static boolean profitClearlyReturned(ItemMarket m, Slot s, long now, Settings settings)
	{
		Horizon h = settings.horizon;
		long remaining = s.quantity - s.filledQuantity;
		Long atBid = profitAt(m, h, s.price, remaining);
		if (atBid == null)
		{
			return false;
		}
		long best = atBid;
		Long raise = profitableRaise(m, s, settings);
		if (raise != null)
		{
			best = Math.max(best, profitAt(m, h, raise, remaining)); // a raise is only valid with a profit
		}
		return best >= settings.minProfit * EngineDefaults.ABORT_RELEASE_PROFIT_MULTIPLE
			&& best >= settings.minProfit + remaining && best >= 1;
	}

	/** Candidates that pass every filter, best first (score = gpPerSlotHour * confidence, ties by item id). */
	public static List<Candidate> rankCandidates(Market market, Account account, Settings settings)
	{
		List<Candidate> out = new ArrayList<>();
		ItemMarket nature = market.get(EngineDefaults.NATURE_RUNE_ITEM_ID);
		for (ItemMarket m : market.items())
		{
			if (hasOfferInSlot(account, m.itemId) || settings.skippedItemIds.contains(m.itemId))
			{
				continue;
			}
			if (settings.requireHistory && !settings.historyReadyIds.contains(m.itemId))
			{
				continue;
			}
			Candidate c = ItemEvaluator.evaluate(m, market.nowSec, account.cash, account.totalCapital,
				exposure(account, m, settings), account.buyLimitUsage.get(m.itemId), settings, nature, market.waitStats);
			if (c.passes())
			{
				out.add(c);
			}
		}
		out.sort(Comparator.comparingDouble((Candidate c) -> c.score).reversed().thenComparingInt(c -> c.itemId));
		return out;
	}

	/**
	 * The best n of {@link #rankCandidates}, as a read-only list (the "Next up" view). Same ranking and filters;
	 * fewer than n when fewer pass, empty when n is zero or negative.
	 */
	public static List<Candidate> topCandidates(Market market, Account account, Settings settings, int n)
	{
		List<Candidate> ranked = rankCandidates(market, account, settings);
		int end = Math.max(0, Math.min(n, ranked.size()));
		return Collections.unmodifiableList(new ArrayList<>(ranked.subList(0, end)));
	}

	/**
	 * First that applies: stop-loss SELL, ABORT, MODIFY, SELL a held item, BUY the top candidate, COLLECT
	 * (finished offers only), WAIT. Open slots are filled before anything is collected, except when the sell
	 * or buy can only be placed after a collect: the items to sell are waiting in a finished slot, the buy needs
	 * gp waiting in one, or there is no free slot (those collects come first, with their own reason).
	 */
	public static Suggestion suggest(Market market, Account account, Settings settings)
	{
		return suggest(market, account, settings, new AbortHold());
	}

	/**
	 * G5 (mode ON only): true when a sell re-price to newPrice must be kept at the old price. The reason checked is the
	 * exit rule when there is one, else the MODIFY's own reason. Needs a known average buy price.
	 */
	static boolean g5Blocks(Settings settings, Long newPrice, Long avgBuy, int itemId, ReasonCode exitReason,
		ReasonCode reason)
	{
		return settings.guardModes.get(GuardModes.Guard.G5) == GuardMode.ON && newPrice != null && avgBuy != null
			&& Guards.g5NoRepriceBelowCost(newPrice, avgBuy, itemId,
				(exitReason != null ? exitReason : reason).name()) == Guards.Verdict.BLOCK;
	}

	/** G6 (mode ON only): the panel warning for a buy more than GUIDE_GAP above the guide price, else null. */
	static String guideWarning(ItemMarket m, long buyPrice, Settings settings)
	{
		if (settings.guardModes.get(GuardModes.Guard.G6) != GuardMode.ON || m == null || m.guidePrice == null || m.guidePrice <= 0
			|| Guards.g6GuidePrice(buyPrice, m.guidePrice) != Guards.Verdict.WARN)
		{
			return null;
		}
		return "Buy price is " + Math.round((buyPrice / (double) m.guidePrice - 1) * 100) + "% above the GE guide price";
	}

	/** As {@link #suggest(Market, Account, Settings)}, with an ABORT memory that lives as long as the caller keeps it. */
	public static Suggestion suggest(Market market, Account account, Settings settings, AbortHold hold)
	{
		Horizon h = settings.horizon;
		long now = market.nowSec;
		int free = account.freeSlots();
		// a collect the player skipped that is the only way to place the next action: shown if nothing else is left
		Suggestion deferredCollect = null;

		// 1. SELL at latest low to cut a loss (needs a free slot)
		if (free > 0)
		{
			for (Holding held : account.held)
			{
				if (hasRunningBuy(account, held.itemId))
				{
					continue; // buy finishes, then collect, then sell; a bad running buy is ABORT's job
				}
				if (isSkipped(settings, SuggestionType.SELL, held.itemId, -1))
				{
					continue; // the player skipped this sell: step 4 leaves it out too, so the next decision shows
				}
				ItemMarket m = market.get(held.itemId);
				if (m == null || !settings.canTrade(m))
				{
					continue; // no prices, or a members item on a free-to-play world (it cannot be sold there)
				}
				Long stopPrice = ItemEvaluator.stopLossPrice(m, held.buyPrice, held.lastBuyFillSec, now, settings);
				if (stopPrice != null)
				{
					Slot waiting = uncollectedBuyOf(account, held.itemId);
					if (waiting != null)
					{
						return collect(waiting, h, ReasonCode.COLLECT_FOR_SELL, 0);
					}
					if (isDeepDrop(stopPrice, held.buyPrice, settings))
					{
						return sellSuggestion(m, held, stopPrice, now, h, ReasonCode.CUT_LOSS_DEEP_DROP);
					}
					if (recoveryWindowOver(held.firstBuyFillSec, held.lastBuyFillSec, now))
					{
						return sellSuggestion(m, held, stopPrice, now, h, ReasonCode.CUT_LOSS_WINDOW_OVER);
					}
					return sellSuggestion(m, held, GeTax.breakevenSellPrice(held.buyPrice, held.itemId), now, h,
						ReasonCode.HOLD_FOR_BREAK_EVEN);
				}
			}
		}

		// 2. ABORT an active buy whose item is blocked (or members under F2P-only), or has fresh prices and net margin <= 0
		for (Slot s : account.slots)
		{
			if (s.empty || !s.buy || !s.isActive() || isSkipped(settings, SuggestionType.ABORT, s.itemId, s.index))
			{
				continue;
			}
			ItemMarket m = market.get(s.itemId);
			if (m == null || !settings.canTrade(m))
			{
				continue; // no prices, or a members item on a free-to-play world (no offer can be changed there)
			}
			ReasonCode rej = ItemEvaluator.itemRejection(m, now, settings);
			if (rej == ReasonCode.NO_PRICE_DATA)
			{
				continue;
			}
			// Stale prices, thin volume and the pump guard mean "we don't know", so they never abort.
			boolean blocked = rej == ReasonCode.BLOCKED_ITEM || rej == ReasonCode.MEMBERS_ITEM_F2P_ONLY;
			boolean fresh = ItemEvaluator.priceAgeSec(m, now) <= EngineDefaults.MAX_PRICE_AGE_SECONDS;
			boolean abort = blocked
				|| (fresh && ItemEvaluator.netMargin(m, h) <= 0 && marginAbortConfirmed(m, s, now, settings))
				|| marketMoveAbort(m, s, now, settings);
			boolean keptByHold = false;
			if (!abort && hold.holds(s, now, EngineDefaults.ABORT_HOLD_SECONDS))
			{
				// steady advice: keep the ABORT for a while, unless profit has clearly returned
				if (profitClearlyReturned(m, s, now, settings))
				{
					hold.release(s);
				}
				else
				{
					abort = true;
					keptByHold = true;
				}
			}
			if (abort)
			{
				if (!keptByHold)
				{
					// only a fresh abort restarts the hold clock; a hold-kept one must be allowed to expire
					hold.abortShown(s, now);
				}
				return new Suggestion(SuggestionType.ABORT, s.itemId, s.price, s.quantity - s.filledQuantity, h,
					0, 0, ItemEvaluator.freshness(m, now), ReasonCode.ABORT_FAILS_FILTERS);
			}
		}

		// 3. MODIFY a stalled offer: it has waited at least repriceMultiple x its expected fill time and the
		// minimum wait, and nothing has filled on it within the minimum-wait window
		for (Slot s : account.slots)
		{
			if (s.empty || !s.isActive() || isSkipped(settings, SuggestionType.MODIFY, s.itemId, s.index)
				|| !rePriceDue(s, now, h))
			{
				continue;
			}
			ItemMarket m = market.get(s.itemId);
			if (m == null || !settings.canTrade(m))
			{
				continue; // no prices, or a members item on a free-to-play world (no offer can be changed there)
			}
			Long newPrice = s.buy ? ItemEvaluator.buyPrice(m, h) : ItemEvaluator.sellPrice(m, h);
			ReasonCode exitReason = null;
			if (!s.buy && s.avgBuyPrice != null)
			{
				Long stopPrice = ItemEvaluator.stopLossPrice(m, s.avgBuyPrice, s.lastBuyFillSec, now, settings);
				if (stopPrice != null)
				{
					boolean deepDrop = isDeepDrop(stopPrice, s.avgBuyPrice, settings);
					if (deepDrop || recoveryWindowOver(s.firstBuyFillSec, s.lastBuyFillSec, now))
					{
						exitReason = deepDrop ? ReasonCode.CUT_LOSS_DEEP_DROP : ReasonCode.CUT_LOSS_WINDOW_OVER;
						newPrice = stopPrice; // a deep drop or an over window: cut the loss, no break-even floor
					}
					else
					{
						long breakEven = GeTax.breakevenSellPrice(s.avgBuyPrice, s.itemId);
						if (s.price >= breakEven)
						{
							continue; // holding for break-even: never re-price a listing down
						}
						newPrice = breakEven;
					}
				}
				else if (newPrice != null)
				{
					newPrice = Math.max(newPrice, GeTax.breakevenSellPrice(s.avgBuyPrice, s.itemId));
				}
			}
			if (newPrice == null || newPrice == s.price)
			{
				continue;
			}
			if (!s.buy && g5Blocks(settings, newPrice, s.avgBuyPrice, s.itemId, exitReason,
				ReasonCode.OFFER_WAITING_TOO_LONG))
			{
				continue; // G5 ON: keep the old price, the new one is below cost
			}
			long remaining = s.quantity - s.filledQuantity;
			Long sellNow = s.buy ? ItemEvaluator.sellPrice(m, h) : null;
			if (s.buy && (sellNow == null || ItemEvaluator.netMargin(m, h) * remaining < Math.max(1, settings.minProfit)))
			{
				// re-pricing a buy to a price that earns nothing (or less than the minimum profit) is no help:
				// leave it to ABORT's own confirmation rules, otherwise wait
				continue;
			}
			return new Suggestion(SuggestionType.MODIFY, s.itemId, newPrice, remaining, h,
				ItemEvaluator.buyPrice(m, h) == null || ItemEvaluator.sellPrice(m, h) == null
					? 0 : ItemEvaluator.netMargin(m, h) * remaining, s.expectedFillHours,
				ItemEvaluator.confidence(m, now, remaining), ReasonCode.OFFER_WAITING_TOO_LONG, 0, exitReason, null);
		}

		// 4. SELL a held item at its suggested sell price (needs a free slot)
		if (free > 0)
		{
			for (Holding held : account.held)
			{
				if (hasRunningBuy(account, held.itemId))
				{
					continue; // never sell (or collect for a sell) while a buy of this item is still running
				}
				if (isSkipped(settings, SuggestionType.SELL, held.itemId, -1))
				{
					continue;
				}
				ItemMarket m = market.get(held.itemId);
				if (m == null || !settings.canTrade(m))
				{
					continue; // no prices, or a members item on a free-to-play world (it cannot be sold there)
				}
				Long sell = ItemEvaluator.sellPrice(m, h);
				if (sell == null)
				{
					continue;
				}
				Slot waiting = uncollectedBuyOf(account, held.itemId);
				if (waiting != null)
				{
					// the units are still sitting in a finished buy slot: they cannot be sold before they are collected
					Suggestion c = collect(waiting, h, ReasonCode.COLLECT_FOR_SELL, 0);
					if (isCollectSkipped(settings, waiting))
					{
						deferredCollect = deferredCollect == null ? c : deferredCollect;
						continue;
					}
					return c;
				}
				// never below break-even (a profit of at least MIN_SELL_PROFIT_GP per item after tax)
				long floor = GeTax.breakevenSellPrice(held.buyPrice, held.itemId);
				return sellSuggestion(m, held, Math.max(sell, floor), now, h, ReasonCode.SELL_HELD);
			}
		}

		// 5. BUY the top-ranked candidate (free slot beyond reserved slots, not sell-only)
		boolean wantsBuy = false;
		if (!settings.sellOnly)
		{
			List<Candidate> ranked = rankCandidates(market, account, settings);
			if (!ranked.isEmpty())
			{
				Candidate c = ranked.get(0);
				wantsBuy = true;
				if (free > account.reservedSlots)
				{
					Slot gpSlot = firstFinishedUncollected(account, false, null);
					if (gpSlot == null)
					{
						gpSlot = firstFinishedUncollected(account, true, null); // a cancelled buy also holds gp
					}
					long inventoryCash = account.carriedCash();
					if (gpSlot != null && account.uncollectedCoins > 0 && c.buyPrice * c.quantity > inventoryCash)
					{
						// the buy needs gp that is still waiting in a finished offer
						Suggestion fundsCollect = collect(gpSlot, h, ReasonCode.COLLECT_FOR_FUNDS, account.uncollectedCoins);
						if (!isCollectSkipped(settings, gpSlot))
						{
							return fundsCollect;
						}
						deferredCollect = deferredCollect == null ? fundsCollect : deferredCollect;
					}
					else
					{
						return new Suggestion(SuggestionType.BUY, c.itemId, c.buyPrice, c.quantity, h,
							c.netMargin * c.quantity, c.cycleHours, c.confidence, ReasonCode.BEST_CANDIDATE, 0, null,
							guideWarning(market.get(c.itemId), c.buyPrice, settings));
					}
				}
			}
		}

		// 6. COLLECT a finished offer. Nothing else to place now, or no slot to place it in.
		Slot anyFinished = firstFinishedUncollected(account, true, null);
		if (anyFinished != null)
		{
			// a sell or buy is waiting for a slot that this collect would free
			boolean sellWaiting = wantsSell(market, account, settings);
			boolean slotShortfall = (sellWaiting && free == 0) || (wantsBuy && free == account.reservedSlots);
			ReasonCode reason = slotShortfall ? ReasonCode.COLLECT_FREE_SLOT : ReasonCode.COLLECT_READY;
			Slot finishedSlot = firstFinishedUncollected(account, true, settings);
			if (finishedSlot != null)
			{
				return collect(finishedSlot, h, reason, 0);
			}
			// every finished slot was skipped: a plain collect stays hidden, a collect that frees a slot may still be shown
			if (reason != ReasonCode.COLLECT_READY && deferredCollect == null)
			{
				deferredCollect = collect(anyFinished, h, reason, 0);
			}
		}
		if (deferredCollect != null)
		{
			return deferredCollect;
		}

		// 7. WAIT, with the reason: no free slot beyond the reserved ones, sell-only, or nothing worth doing
		if (wantsBuy || (free == 0 && wantsSell(market, account, settings)))
		{
			return Suggestion.wait(h, ReasonCode.WAIT_NO_FREE_SLOT);
		}
		if (settings.sellOnly)
		{
			return Suggestion.wait(h, ReasonCode.WAIT_SELL_ONLY);
		}
		return Suggestion.wait(h);
	}

	/** True when the player skipped this suggestion and the skip is still held. */
	private static boolean isSkipped(Settings settings, SuggestionType type, int itemId, int slot)
	{
		return !settings.skippedKeys.isEmpty() && settings.skippedKeys.contains(new SkipKey(type, itemId, slot));
	}

	/** A collect is about the slot, not the item, so its skip key has item 0. */
	private static boolean isCollectSkipped(Settings settings, Slot s)
	{
		return isSkipped(settings, SuggestionType.COLLECT, 0, s.index);
	}

	/**
	 * First finished slot with items or gp waiting; with anySide false only a sell slot (its gp) counts. With
	 * settings given, a slot whose collect the player skipped is passed over.
	 */
	private static Slot firstFinishedUncollected(Account account, boolean anySide, Settings settings)
	{
		for (Slot s : account.slots)
		{
			if (settings != null && !s.empty && isCollectSkipped(settings, s))
			{
				continue;
			}
			if (!s.empty && s.finished && s.hasUncollected && (anySide || !s.buy))
			{
				return s;
			}
		}
		return null;
	}

	/** True when any slot holds an active (not finished) BUY offer for the item. Stateless: offer status only. */
	private static boolean hasRunningBuy(Account account, int itemId)
	{
		for (Slot s : account.slots)
		{
			if (!s.empty && s.buy && s.isActive() && s.itemId == itemId)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * A finished buy slot with units of this item waiting in it: the held units are not in the inventory yet.
	 * A finished slot always has something waiting (the adapter derives {@code hasUncollected} from the live offer,
	 * not from memory); a cancelled buy that filled nothing holds only gp, so it has no units to collect.
	 */
	private static Slot uncollectedBuyOf(Account account, int itemId)
	{
		for (Slot s : account.slots)
		{
			if (!s.empty && s.finished && s.hasUncollected && s.buy && s.itemId == itemId && s.filledQuantity > 0)
			{
				return s;
			}
		}
		return null;
	}

	private static boolean wantsSell(Market market, Account account, Settings settings)
	{
		for (Holding held : account.held)
		{
			ItemMarket m = market.get(held.itemId);
			if (m != null && settings.canTrade(m) && ItemEvaluator.sellPrice(m, settings.horizon) != null)
			{
				return true;
			}
		}
		return false;
	}

	private static Suggestion collect(Slot s, Horizon h, ReasonCode reason, long collectGp)
	{
		return new Suggestion(SuggestionType.COLLECT, s.itemId, s.price, s.filledQuantity, h, 0, 0, 1.0, reason,
			collectGp);
	}

	/**
	 * Gp already in an item: held units at their buy cost (the current buy price when the cost is unknown) plus
	 * the gp still committed in its open buy offers (unfilled quantity x offer price).
	 */
	static long exposure(Account account, ItemMarket m, Settings settings)
	{
		Long fallback = ItemEvaluator.buyPrice(m, settings.horizon);
		long total = 0L;
		for (Holding h : account.held)
		{
			if (h.itemId == m.itemId && h.quantity > 0)
			{
				long cost = h.buyPrice > 0 ? h.buyPrice : (fallback == null ? 0L : fallback);
				total += h.quantity * cost;
			}
		}
		for (Slot s : account.slots)
		{
			if (!s.empty && s.buy && !s.finished && s.itemId == m.itemId && s.quantity > s.filledQuantity)
			{
				total += (s.quantity - s.filledQuantity) * s.price;
			}
		}
		return total;
	}

	/** True when any slot holds an offer (buy or sell) for the item. */
	private static boolean hasOfferInSlot(Account account, int itemId)
	{
		for (Slot s : account.slots)
		{
			if (!s.empty && s.itemId == itemId)
			{
				return true;
			}
		}
		return false;
	}

	private static Suggestion sellSuggestion(ItemMarket m, Holding held, long price, long now, Horizon h,
		ReasonCode reason)
	{
		long profit = (price - GeTax.tax(price, held.itemId) - held.buyPrice) * held.quantity;
		double sellFill = m.highPriceVolume1h > 0
			? held.quantity / (EngineDefaults.FILL_CAPTURE_SHARE * m.highPriceVolume1h) : 0.0;
		return new Suggestion(SuggestionType.SELL, held.itemId, price, held.quantity, h, profit, sellFill,
			ItemEvaluator.confidence(m, now, held.quantity), reason);
	}
}
