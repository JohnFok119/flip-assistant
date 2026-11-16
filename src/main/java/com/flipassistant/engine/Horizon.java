package com.flipassistant.engine;

/**
 * Horizons. Quick prices off the latest trade; Swing and Long off the 1h averages. Long is timed from the bundled
 * wait stats (its median fill hours), not from the volume fill estimate.
 */
public enum Horizon
{
	QUICK(EngineDefaults.HORIZON_HOURS_QUICK, EngineDefaults.MAX_CYCLE_HOURS_QUICK),
	SWING(EngineDefaults.HORIZON_HOURS_SWING, EngineDefaults.MAX_CYCLE_HOURS_SWING),
	LONG(EngineDefaults.HORIZON_HOURS_LONG, EngineDefaults.MAX_CYCLE_HOURS_LONG);

	public final double horizonHours;
	public final double maxCycleHours;

	Horizon(double horizonHours, double maxCycleHours)
	{
		this.horizonHours = horizonHours;
		this.maxCycleHours = maxCycleHours;
	}

	/** True for Swing and Long: the horizons that wait on the 1h averages rather than the latest trade. */
	public boolean isSwingLike()
	{
		return this != QUICK;
	}
}
