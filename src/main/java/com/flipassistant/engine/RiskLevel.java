package com.flipassistant.engine;

public enum RiskLevel
{
	LOW(EngineDefaults.RISK_MAX_SHARE_LOW, EngineDefaults.STOP_LOSS_LOW, EngineDefaults.MIN_HOURLY_VOLUME_LOW),
	MEDIUM(EngineDefaults.RISK_MAX_SHARE_MEDIUM, EngineDefaults.STOP_LOSS_MEDIUM, EngineDefaults.MIN_HOURLY_VOLUME_MEDIUM),
	HIGH(EngineDefaults.RISK_MAX_SHARE_HIGH, EngineDefaults.STOP_LOSS_HIGH, EngineDefaults.MIN_HOURLY_VOLUME_HIGH),
	/** The player's own values; the defaults here, used for empty fields, are Medium's. */
	CUSTOM(EngineDefaults.RISK_MAX_SHARE_MEDIUM, EngineDefaults.STOP_LOSS_MEDIUM, EngineDefaults.MIN_HOURLY_VOLUME_MEDIUM);

	/** Max share of total capital in one item. */
	public final double maxShare;
	/** Fraction below the buy price at which a held item is sold to cut the loss. */
	public final double stopLoss;
	/** Minimum thinner-side hourly volume (units/hour). */
	public final long minHourlyVolume;

	RiskLevel(double maxShare, double stopLoss, long minHourlyVolume)
	{
		this.maxShare = maxShare;
		this.stopLoss = stopLoss;
		this.minHourlyVolume = minHourlyVolume;
	}
}
