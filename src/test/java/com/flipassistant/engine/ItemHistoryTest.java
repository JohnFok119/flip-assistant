package com.flipassistant.engine;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** Mirrors the formulas in pipeline/src/osrs_pipeline/guard_replay.py (same numbers as its test_guard_replay.py cases). */
public class ItemHistoryTest
{
	private static final long AT = 1_700_000_000L;

	private static ItemHistory.Bucket b(long ts, Long hi, Long lo)
	{
		return new ItemHistory.Bucket(ts, hi, lo);
	}

	/** test_spread_noise_excludes_bucket_still_open: 39 buckets alternating mid 1000 / 1020. */
	private static List<ItemHistory.Bucket> alternating5m()
	{
		List<ItemHistory.Bucket> rows = new ArrayList<>();
		for (int k = 39; k >= 1; k--)
		{
			long off = k % 2 != 0 ? 20 : 0;
			rows.add(b(AT - 300L * k, 1000 + off + 5, 1000 + off - 5));
		}
		return rows;
	}

	@Test
	public void noiseIsMedianOfConsecutiveMidChanges()
	{
		Double noise = ItemHistory.spreadNoisePct(alternating5m(), AT);
		// 38 pairs, each a swing of 20 on a 1000/1020 base: ~1.96-2.0 percent
		assertEquals(1.98, noise, 0.05);
	}

	@Test
	public void noiseExcludesBucketStillOpen()
	{
		List<ItemHistory.Bucket> rows = alternating5m();
		Double base = ItemHistory.spreadNoisePct(rows, AT);
		rows.add(b(AT - 299, 1_000_000L, 900_000L)); // starts inside the last step: not yet known
		assertEquals(base, ItemHistory.spreadNoisePct(rows, AT));
	}

	@Test
	public void noiseIsNullBelowTwelvePairs()
	{
		List<ItemHistory.Bucket> rows = new ArrayList<>();
		for (int k = 12; k >= 1; k--) // 12 buckets = 11 pairs
		{
			rows.add(b(AT - 300L * k, 1010L + (k % 2) * 20, 990L + (k % 2) * 20));
		}
		assertNull(ItemHistory.spreadNoisePct(rows, AT));
		rows.add(0, b(AT - 300L * 13, 1010L, 990L)); // 12 pairs: enough
		assertEquals(true, ItemHistory.spreadNoisePct(rows, AT) != null);
	}

	@Test
	public void noiseSkipsPairsThatAreNotExactlyOneStepApart()
	{
		// 13 contiguous buckets = 12 pairs: enough
		List<ItemHistory.Bucket> rows = new ArrayList<>();
		for (int k = 13; k >= 1; k--)
		{
			rows.add(b(AT - 300L * k, 1010L + (k % 2) * 20, 990L + (k % 2) * 20));
		}
		assertEquals(true, ItemHistory.spreadNoisePct(rows, AT) != null);
		// a 600 s gap in the middle drops that pair: 11 pairs left, so null
		List<ItemHistory.Bucket> gap = new ArrayList<>();
		for (ItemHistory.Bucket x : rows)
		{
			gap.add(x.timestampSec < AT - 300L * 7 ? b(x.timestampSec - 300, x.avgHigh, x.avgLow) : x);
		}
		assertNull(ItemHistory.spreadNoisePct(gap, AT));
	}

	@Test
	public void noiseIgnoresBucketsWithMissingSide()
	{
		List<ItemHistory.Bucket> rows = alternating5m();
		rows.add(b(AT - 300, null, 1L));
		assertEquals(ItemHistory.spreadNoisePct(alternating5m(), AT), ItemHistory.spreadNoisePct(rows, AT));
	}

	/** test_trend_excludes_bucket_still_open: 59 hourly buckets with avg low 1000. */
	private static List<ItemHistory.Bucket> flat1h()
	{
		List<ItemHistory.Bucket> rows = new ArrayList<>();
		for (int k = 1; k < 60; k++)
		{
			rows.add(b(AT - 3600L * k, null, 1000L));
		}
		return rows;
	}

	@Test
	public void trendExcludesBucketStillOpen()
	{
		List<ItemHistory.Bucket> rows = flat1h();
		assertEquals(0.0, ItemHistory.trend7dPct(rows, AT, ItemHistory.STEP_1H), 0.0);
		rows.add(b(AT - 1, null, 2000L)); // starts inside the last hour: excluded
		assertEquals(0.0, ItemHistory.trend7dPct(rows, AT, ItemHistory.STEP_1H), 0.0);
		rows.add(b(AT - 3600, null, 2000L)); // ended exactly at AT: included, newest low 2000 vs oldest 1000
		assertEquals(100.0, ItemHistory.trend7dPct(rows, AT, ItemHistory.STEP_1H), 0.0);
	}

	@Test
	public void trendIsNullBelowTwentyFourPoints()
	{
		List<ItemHistory.Bucket> rows = new ArrayList<>();
		for (int k = 23; k >= 1; k--)
		{
			rows.add(b(AT - 3600L * k, null, 1000L));
		}
		assertNull(ItemHistory.trend7dPct(rows, AT, ItemHistory.STEP_1H));
		rows.add(b(AT - 3600L * 24, null, 900L)); // 24 points: enough; newest 1000 vs oldest 900
		assertEquals(100.0 / 9.0, ItemHistory.trend7dPct(rows, AT, ItemHistory.STEP_1H), 1e-9);
	}

	@Test
	public void trendIgnoresBucketsOlderThanSevenDays()
	{
		List<ItemHistory.Bucket> rows = flat1h();
		rows.add(b(AT - 8L * 24 * 3600, null, 10L));
		assertEquals(0.0, ItemHistory.trend7dPct(rows, AT, ItemHistory.STEP_1H), 0.0);
	}

	/** test_nature_instabuy_excludes_bucket_still_open. */
	@Test
	public void instabuyTakesLatestCompleteBucket()
	{
		List<ItemHistory.Bucket> rows = new ArrayList<>();
		rows.add(b(AT - 600, 150L, 140L));
		rows.add(b(AT - 300, 160L, 150L));
		rows.add(b(AT - 299, 999L, 990L));
		rows.add(b(AT, 888L, 880L));
		assertEquals(Long.valueOf(160), ItemHistory.instabuy5m(rows, AT));
	}

	@Test
	public void instabuyIsNullWhenOlderThanAnHour()
	{
		List<ItemHistory.Bucket> rows = new ArrayList<>();
		rows.add(b(AT - 3700, 150L, 140L));
		assertNull(ItemHistory.instabuy5m(rows, AT));
	}

	@Test
	public void ofCountsSamplesAndFillsAllFields()
	{
		ItemHistory h = ItemHistory.of(alternating5m(), flat1h(), AT, 1);
		assertEquals(39, h.samples5m);
		assertEquals(59, h.samples1h);
		assertEquals(0.0, h.trend7dPct, 0.0);
		assertEquals(Long.valueOf(1025), h.instabuy5m); // newest complete bucket (k=1): 1000 + 20 + 5
	}
}
