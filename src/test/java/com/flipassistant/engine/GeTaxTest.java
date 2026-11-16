package com.flipassistant.engine;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeTaxTest
{
	private static final int ITEM = 4151;

	@Test
	public void noTaxUnder50Gp()
	{
		assertEquals(0, GeTax.tax(49, ITEM));
		assertEquals(0, GeTax.tax(1, ITEM));
	}

	@Test
	public void fiftyGpPaysOne()
	{
		assertEquals(1, GeTax.tax(50, ITEM));
	}

	@Test
	public void hundredGpPaysTwo()
	{
		assertEquals(2, GeTax.tax(100, ITEM));
	}

	@Test
	public void roundsDown()
	{
		assertEquals(1, GeTax.tax(99, ITEM));
		assertEquals(21, GeTax.tax(1099, ITEM));
	}

	@Test
	public void justUnderTheCap()
	{
		assertEquals(4_999_999, GeTax.tax(249_999_999L, ITEM));
	}

	@Test
	public void cappedAtFiveMillion()
	{
		assertEquals(5_000_000, GeTax.tax(250_000_000L, ITEM));
		assertEquals(5_000_000, GeTax.tax(1_000_000_000L, ITEM));
	}

	@Test
	public void exemptItemPaysNothing()
	{
		assertEquals(0, GeTax.tax(1_000_000L, 13190)); // old school bond
		assertEquals(0, GeTax.tax(5_000L, 2347)); // hammer
	}

	@Test
	public void exemptListShape()
	{
		assertEquals(48,GeTax.EXEMPT_ITEM_IDS.size());
		assertTrue(GeTax.EXEMPT_ITEM_IDS.contains(13190));
		assertFalse(GeTax.EXEMPT_ITEM_IDS.contains(ITEM));
	}

	@Test
	public void breakevenCoversTheBuyPriceAndOneGp()
	{
		// 85 - 1 = 84 is not >= 85; 86 - 1 = 85 is
		assertEquals(86, GeTax.breakevenSellPrice(84, ITEM));
	}

	@Test
	public void breakevenUnderTheTaxFloorIsJustBuyPlusOne()
	{
		assertEquals(11, GeTax.breakevenSellPrice(10, ITEM));
		// 49 pays no tax, 50 pays 1: a buy of 48 needs 49
		assertEquals(49, GeTax.breakevenSellPrice(48, ITEM));
		// a buy of 49 needs 50 - 1 >= 50, which fails; 51 - 1 = 50 works
		assertEquals(51, GeTax.breakevenSellPrice(49, ITEM));
	}

	@Test
	public void breakevenOfAnExemptItemIsBuyPlusOne()
	{
		int exempt = GeTax.EXEMPT_ITEM_IDS.iterator().next();
		assertEquals(1_001, GeTax.breakevenSellPrice(1_000, exempt));
	}

	@Test
	public void breakevenUsesTheTaxCapOnExpensiveItems()
	{
		long buy = 1_000_000_000L;
		long p = GeTax.breakevenSellPrice(buy, ITEM);
		assertEquals(buy + 1 + GeTax.MAX_TAX, p);
		assertTrue(p - GeTax.tax(p, ITEM) >= buy + 1);
		assertFalse((p - 1) - GeTax.tax(p - 1, ITEM) >= buy + 1);
	}

	@Test
	public void breakevenIsTheSmallestPriceThatNetsEnough()
	{
		for (long buy : new long[] {1, 47, 84, 99, 100, 149, 150, 999, 1_234, 56_789, 3_000_000})
		{
			long p = GeTax.breakevenSellPrice(buy, ITEM);
			assertTrue(p - GeTax.tax(p, ITEM) >= buy + 1);
			assertFalse((p - 1) - GeTax.tax(p - 1, ITEM) >= buy + 1);
		}
	}
}
