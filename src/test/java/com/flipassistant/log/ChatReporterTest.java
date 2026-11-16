package com.flipassistant.log;

import com.flipassistant.engine.Holding;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ChatReporterTest
{
	private static final int PLANK = 960;

	@Test
	public void boughtMessage()
	{
		assertEquals("Flip Assistant: Bought 1,594 × Plank at 113 gp",
			ChatReporter.boughtMessage("Plank", 1594, 113));
	}

	@Test
	public void soldMessageWithProfit()
	{
		// bought at 113, sold at 118: (5 x 1,594) - (2 x 1,594) tax = 4,782 profit
		long profit = ChatReporter.sellProfit(PLANK, 1594, 118, 113);
		assertEquals(4_782, profit);
		assertEquals("Flip Assistant: Sold 1,594 × Plank at 118 gp (+4,782 profit)",
			ChatReporter.soldMessage("Plank", 1594, 118, profit));
	}

	@Test
	public void soldMessageWithALoss()
	{
		long profit = ChatReporter.sellProfit(PLANK, 100, 100, 130);
		assertEquals(-3_200, profit);
		assertEquals("Flip Assistant: Sold 100 × Plank at 100 gp (-3,200 profit)",
			ChatReporter.soldMessage("Plank", 100, 100, profit));
	}

	@Test
	public void soldMessageLeavesProfitOutWithoutABuyPrice()
	{
		assertEquals("Flip Assistant: Sold 1,594 × Plank at 118 gp",
			ChatReporter.soldMessage("Plank", 1594, 118, null));
	}

	@Test
	public void profitTakesTheGeTaxOff()
	{
		// 1,000 sold: tax 20 each; (1,000 - 900 - 20) x 10
		assertEquals(800, ChatReporter.sellProfit(PLANK, 10, 1_000, 900));
		// an item under 50 gp pays no tax
		assertEquals(10 * 5, ChatReporter.sellProfit(PLANK, 10, 20, 15));
	}

	@Test
	public void cancelledMessage()
	{
		assertEquals("Flip Assistant: Cancelled buy of Yew logs (3,520 of 12,000 filled)",
			ChatReporter.cancelledMessage(true, "Yew logs", 3_520, 12_000));
		assertEquals("Flip Assistant: Cancelled sell of Yew logs (0 of 50 filled)",
			ChatReporter.cancelledMessage(false, "Yew logs", 0, 50));
	}

	@Test
	public void averageBuyPriceComesFromTheTrackedHoldings()
	{
		java.util.List<Holding> held = Arrays.asList(new Holding(1, 5, 10), new Holding(PLANK, 20, 113));
		assertEquals(Long.valueOf(113), ChatReporter.averageBuyPrice(held, PLANK));
		assertNull(ChatReporter.averageBuyPrice(held, 2));
		assertNull(ChatReporter.averageBuyPrice(Collections.<Holding>emptyList(), PLANK));
	}
}
