package com.flipassistant.engine;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class LikelyTest
{
	@Test
	public void halfOfTheFirst60KAndATenthOfTheRest()
	{
		assertEquals(0, Likely.profit(0));
		assertEquals(10_000, Likely.profit(20_000));
		assertEquals(30_000, Likely.profit(60_000));
		assertEquals(44_000, Likely.profit(200_000));
	}

	@Test
	public void hoursByHorizon()
	{
		assertEquals(3.5, Likely.hours(1, Horizon.QUICK), 1e-9);
		assertEquals(5.5, Likely.hours(1, Horizon.SWING), 1e-9);
		assertEquals(14.5, Likely.hours(1, Horizon.LONG), 1e-9);
	}
}
