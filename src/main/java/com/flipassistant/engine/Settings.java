package com.flipassistant.engine;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public final class Settings
{
	public final RiskLevel risk;
	public final Horizon horizon;
	/** Minimum total profit (gp) for one flip. */
	public final long minProfit;
	/** Minimum margin after tax as a percent of the buy price (0 = off). */
	public final double minMarginPercent;
	public final boolean f2pOnly;
	/** Never suggest BUY. */
	public final boolean sellOnly;
	public final Set<Integer> blockedItemIds;
	/** Effective max share of total capital in one item (fraction, 0..1): the risk default or the player's override. */
	public final double maxShare;
	/** Effective stop-loss (fraction below the buy price): the risk default or the player's override. */
	public final double stopLoss;
	/** Effective minimum thinner-side hourly volume (units/hour): the risk default or the player's override. */
	public final long minHourlyVolume;
	/** Items currently skipped by the player; excluded from BUY candidates. */
	public final Set<Integer> skippedItemIds;
	/** Every skip still held (any suggestion type): see {@link SkipKey}. The BUY ones are also in skippedItemIds. */
	public final Set<SkipKey> skippedKeys;
	/** One mode per engine guard G1..G7 (defaults in {@link GuardModes.Guard}). */
	public final GuardModes guardModes;
	/** Items whose price history is loaded (or failed to load); used only when requireHistory is true. */
	public final Set<Integer> historyReadyIds;
	/** Hold BUY candidates back until they are in historyReadyIds. */
	public final boolean requireHistory;
	/**
	 * The player is on a free-to-play world, where members items cannot be traded at all: no BUY, SELL, MODIFY or
	 * ABORT for them (f2pOnly only keeps members items out of new buys, and aborts running ones).
	 */
	public final boolean f2pWorld;

	/** Risk-level defaults for the three thresholds, no skipped items. */
	public Settings(RiskLevel risk, Horizon horizon, long minProfit, boolean f2pOnly, boolean sellOnly,
		Set<Integer> blockedItemIds)
	{
		this(risk, horizon, minProfit, f2pOnly, sellOnly, blockedItemIds, null, null, null,
			Collections.<Integer>emptySet());
	}

	/** A null override uses the risk level's default. */
	public Settings(RiskLevel risk, Horizon horizon, long minProfit, boolean f2pOnly, boolean sellOnly,
		Set<Integer> blockedItemIds, Double maxShareOverride, Double stopLossOverride,
		Long minHourlyVolumeOverride, Set<Integer> skippedItemIds)
	{
		this(risk, horizon, minProfit, f2pOnly, sellOnly, blockedItemIds, maxShareOverride, stopLossOverride,
			minHourlyVolumeOverride, skippedItemIds, Collections.<SkipKey>emptySet());
	}

	/** Also the skipped suggestions of every type (a BUY skip is read from skippedItemIds). */
	public Settings(RiskLevel risk, Horizon horizon, long minProfit, boolean f2pOnly, boolean sellOnly,
		Set<Integer> blockedItemIds, Double maxShareOverride, Double stopLossOverride,
		Long minHourlyVolumeOverride, Set<Integer> skippedItemIds, Set<SkipKey> skippedKeys)
	{
		this(risk, horizon, minProfit, 0.0, f2pOnly, sellOnly, blockedItemIds, maxShareOverride, stopLossOverride,
			minHourlyVolumeOverride, skippedItemIds, skippedKeys);
	}

	/** Also the minimum margin percent (0 = off). */
	public Settings(RiskLevel risk, Horizon horizon, long minProfit, double minMarginPercent, boolean f2pOnly,
		boolean sellOnly, Set<Integer> blockedItemIds, Double maxShareOverride, Double stopLossOverride,
		Long minHourlyVolumeOverride, Set<Integer> skippedItemIds, Set<SkipKey> skippedKeys)
	{
		this(risk, horizon, minProfit, minMarginPercent, f2pOnly, sellOnly, blockedItemIds, maxShareOverride,
			stopLossOverride, minHourlyVolumeOverride, skippedItemIds, skippedKeys, GuardModes.defaults(),
			Collections.<Integer>emptySet(), false);
	}

	/** Also the guard modes and the history gate. */
	public Settings(RiskLevel risk, Horizon horizon, long minProfit, double minMarginPercent, boolean f2pOnly,
		boolean sellOnly, Set<Integer> blockedItemIds, Double maxShareOverride, Double stopLossOverride,
		Long minHourlyVolumeOverride, Set<Integer> skippedItemIds, Set<SkipKey> skippedKeys,
		GuardModes guardModes, Set<Integer> historyReadyIds, boolean requireHistory)
	{
		this(risk, horizon, minProfit, minMarginPercent, f2pOnly, sellOnly, blockedItemIds, maxShareOverride,
			stopLossOverride, minHourlyVolumeOverride, skippedItemIds, skippedKeys, guardModes, historyReadyIds,
			requireHistory, false);
	}

	/** Also whether the player is on a free-to-play world. */
	public Settings(RiskLevel risk, Horizon horizon, long minProfit, double minMarginPercent, boolean f2pOnly,
		boolean sellOnly, Set<Integer> blockedItemIds, Double maxShareOverride, Double stopLossOverride,
		Long minHourlyVolumeOverride, Set<Integer> skippedItemIds, Set<SkipKey> skippedKeys,
		GuardModes guardModes, Set<Integer> historyReadyIds, boolean requireHistory, boolean f2pWorld)
	{
		this.f2pWorld = f2pWorld;
		this.guardModes = guardModes == null ? GuardModes.defaults() : guardModes;
		this.historyReadyIds = Collections.unmodifiableSet(new HashSet<>(historyReadyIds));
		this.requireHistory = requireHistory;
		this.minMarginPercent = Math.max(0.0, minMarginPercent);
		this.skippedKeys = Collections.unmodifiableSet(new HashSet<>(skippedKeys));
		this.risk = risk;
		this.horizon = horizon;
		this.minProfit = minProfit;
		this.f2pOnly = f2pOnly;
		this.sellOnly = sellOnly;
		this.blockedItemIds = Collections.unmodifiableSet(new HashSet<>(blockedItemIds));
		this.maxShare = maxShareOverride == null ? risk.maxShare : maxShareOverride;
		this.stopLoss = stopLossOverride == null ? risk.stopLoss : stopLossOverride;
		this.minHourlyVolume = minHourlyVolumeOverride == null ? risk.minHourlyVolume : minHourlyVolumeOverride;
		this.skippedItemIds = Collections.unmodifiableSet(new HashSet<>(skippedItemIds));
	}

	/** A copy with f2pWorld set; every other field unchanged. */
	public Settings withF2pWorld(boolean onF2pWorld)
	{
		return new Settings(risk, horizon, minProfit, minMarginPercent, f2pOnly, sellOnly, blockedItemIds, maxShare,
			stopLoss, minHourlyVolume, skippedItemIds, skippedKeys, guardModes, historyReadyIds, requireHistory,
			onF2pWorld);
	}

	/** False when the item is members and the player is on a free-to-play world (it cannot be traded there). */
	public boolean canTrade(ItemMarket m)
	{
		return !(f2pWorld && m != null && m.members);
	}
}
