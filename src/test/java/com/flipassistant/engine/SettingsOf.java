package com.flipassistant.engine;

import java.util.Collections;
import java.util.Set;

/** Short forms of the Settings constructor, kept for the tests; main code uses the full constructors. */
public final class SettingsOf
{
	private SettingsOf() {}

	/** Risk-level defaults for the three thresholds, no skipped items. */
	public static Settings of(RiskLevel risk, Horizon horizon, long minProfit, boolean f2pOnly, boolean sellOnly,
		Set<Integer> blockedItemIds)
	{
		return of(risk, horizon, minProfit, f2pOnly, sellOnly, blockedItemIds, null, null, null,
			Collections.<Integer>emptySet());
	}

	/** A null override uses the risk level's default. */
	public static Settings of(RiskLevel risk, Horizon horizon, long minProfit, boolean f2pOnly, boolean sellOnly,
		Set<Integer> blockedItemIds, Double maxShareOverride, Double stopLossOverride,
		Long minHourlyVolumeOverride, Set<Integer> skippedItemIds)
	{
		return of(risk, horizon, minProfit, f2pOnly, sellOnly, blockedItemIds, maxShareOverride, stopLossOverride,
			minHourlyVolumeOverride, skippedItemIds, Collections.<SkipKey>emptySet());
	}

	/** Also the skipped suggestions of every type. */
	public static Settings of(RiskLevel risk, Horizon horizon, long minProfit, boolean f2pOnly, boolean sellOnly,
		Set<Integer> blockedItemIds, Double maxShareOverride, Double stopLossOverride,
		Long minHourlyVolumeOverride, Set<Integer> skippedItemIds, Set<SkipKey> skippedKeys)
	{
		return of(risk, horizon, minProfit, 0.0, f2pOnly, sellOnly, blockedItemIds, maxShareOverride,
			stopLossOverride, minHourlyVolumeOverride, skippedItemIds, skippedKeys);
	}

	/** Also the minimum margin percent (0 = off). */
	public static Settings of(RiskLevel risk, Horizon horizon, long minProfit, double minMarginPercent,
		boolean f2pOnly, boolean sellOnly, Set<Integer> blockedItemIds, Double maxShareOverride,
		Double stopLossOverride, Long minHourlyVolumeOverride, Set<Integer> skippedItemIds,
		Set<SkipKey> skippedKeys)
	{
		return new Settings(risk, horizon, minProfit, minMarginPercent, f2pOnly, sellOnly, blockedItemIds,
			maxShareOverride, stopLossOverride, minHourlyVolumeOverride, skippedItemIds, skippedKeys,
			GuardModes.defaults(), Collections.<Integer>emptySet(), false);
	}
}
