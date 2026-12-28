package com.flipassistant.engine;

import java.util.*;

/** Immutable: one {@link GuardMode} per guard G1..G8. */
public final class GuardModes
{
	/**
	 * G1 safety buffer, G2 size by margin, G3 trend, G4 alch floor, G5 no re-price below cost, G6 guide price,
	 * G7 fill odds, G8 buy rules ({@link BuyRules}, not part of the review). Defaults from the replay review of
	 * 2026-11-15: only G5 saved money over 210 logged buys, G6 only adds a warning line, the rest blocked mostly winners, so they start OFF.
	 */
	public enum Guard
	{
		G1("Safety buffer", GuardMode.OFF, true),
		G2("Size by margin", GuardMode.OFF, false),
		G3("Trend", GuardMode.OFF, true),
		G4("Alch floor", GuardMode.OFF, true),
		G5("No re-price below cost", GuardMode.ON, false),
		G6("Guide price", GuardMode.ON, false),
		G7("Fill odds", GuardMode.OFF, false),
		G8("Buy rules", GuardMode.OFF, true);

		public final String title;
		/** The mode used when the player has not picked one. */
		public final GuardMode defaultMode;
		/** Reads the downloaded price history (5m noise or 7-day trend). */
		public final boolean usesHistory;

		Guard(String title, GuardMode defaultMode, boolean usesHistory)
		{
			this.title = title;
			this.defaultMode = defaultMode;
			this.usesHistory = usesHistory;
		}
	}

	private final Map<Guard, GuardMode> modes;

	/** Missing or null entries take the guard's default mode. */
	public GuardModes(Map<Guard, GuardMode> given)
	{
		EnumMap<Guard, GuardMode> m = new EnumMap<>(Guard.class);
		for (Guard g : Guard.values())
		{
			GuardMode v = given == null ? null : given.get(g);
			m.put(g, v == null ? g.defaultMode : v);
		}
		this.modes = Collections.unmodifiableMap(m);
	}

	public static GuardModes defaults()
	{
		return new GuardModes(null);
	}

	public GuardMode get(Guard g)
	{
		return modes.get(g);
	}

	public Map<Guard, GuardMode> asMap()
	{
		return modes;
	}

	public GuardModes with(Guard g, GuardMode mode)
	{
		EnumMap<Guard, GuardMode> m = new EnumMap<>(Guard.class);
		m.putAll(modes);
		m.put(g, mode);
		return new GuardModes(m);
	}

	/** True when a guard that reads the price history is not OFF; only then is history downloaded. */
	public boolean needsHistory()
	{
		for (Map.Entry<Guard, GuardMode> e : modes.entrySet())
		{
			if (e.getKey().usesHistory && e.getValue() != GuardMode.OFF)
			{
				return true;
			}
		}
		return false;
	}

	public boolean anyActive()
	{
		for (GuardMode m : modes.values())
		{
			if (m != GuardMode.OFF)
			{
				return true;
			}
		}
		return false;
	}
}
