package com.flipassistant.ui;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SessionSummaryTest
{
	@Test
	public void showsProfitHourlyFlipsAndBenchmarkForAGoodSession()
	{
		// 454K in 2 hours = 227K/hr: exactly on the benchmark
		SessionSummary s = new SessionSummary(454_000, 12, 2.0);
		assertEquals(227_000, s.hourlyProfit());
		assertEquals("+454K gp", s.profitText());
		assertEquals("+227K gp/hr", s.hourlyText());
		assertEquals("12", s.flipsText());
		assertEquals("+0%", s.benchmarkText());
	}

	@Test
	public void showsABenchmarkGapBelowAndAbove()
	{
		assertEquals("−56%", new SessionSummary(100_000, 3, 1.0).benchmarkText());
		assertEquals("+100%", new SessionSummary(454_000, 3, 1.0).benchmarkText());
	}

	@Test
	public void aLossShowsWithoutAPlusSign()
	{
		SessionSummary s = new SessionSummary(-30_000, 2, 1.0);
		assertEquals("-30K gp", s.profitText());
		assertEquals("-30K gp/hr", s.hourlyText());
	}

	@Test
	public void noCountedTimeMeansNoHourlyRate()
	{
		SessionSummary s = SessionSummary.EMPTY;
		assertEquals(0, s.hourlyProfit());
		assertEquals("0 gp", s.profitText());
		assertEquals("-", s.hourlyText());
		assertEquals("-", s.benchmarkText());
		assertEquals("0", s.flipsText());
	}
}
