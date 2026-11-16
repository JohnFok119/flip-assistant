package com.flipassistant.alch;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AlchCastTest {

    private static final long TS = 1_000_000L;

    @Test
    public void profitUsesTheTrackedBuyPriceAndTheNatureRune() {
        // alch 1,200, bought for 700 through the GE, nature rune 100: 1,200 - 700 - 100 = 400. The GE price is ignored.
        AlchCast c = AlchCast.price(TS, 1000, 1_200, 700L, 650, 100);
        assertEquals(700, c.itemCost);
        assertEquals(100, c.natureCost);
        assertEquals(400, c.profit);
        assertTrue(c.isCostKnown());
    }

    @Test
    public void unknownBuyPriceFallsBackToTheGrandExchangeInstantSellPrice() {
        AlchCast c = AlchCast.price(TS, 1000, 1_200, null, 650, 100);
        assertEquals(650, c.itemCost);
        assertEquals(450, c.profit);
        assertTrue(c.isCostKnown());
        // a tracked price of 0 is not a real price either
        assertEquals(650, AlchCast.price(TS, 1000, 1_200, 0L, 650, 100).itemCost);
    }

    @Test
    public void unknownCostEverywhereCountsAsGrossOnlyAndIsFlagged() {
        AlchCast c = AlchCast.price(TS, 1000, 1_200, null, null, 100);
        assertEquals(AlchCast.UNKNOWN, c.itemCost);
        assertEquals(1_200, c.highalch);
        assertEquals(0, c.profit);
        assertFalse(c.isCostKnown());
    }

    @Test
    public void unknownNatureRuneAlsoFlagsTheCast() {
        AlchCast c = AlchCast.price(TS, 1000, 1_200, 700L, 650, null);
        assertEquals(AlchCast.UNKNOWN, c.natureCost);
        assertEquals(0, c.profit);
        assertFalse(c.isCostKnown());
    }

    @Test
    public void aLossIsKeptAsANegativeProfit() {
        // cost 1,150 + rune 100 is more than the 1,200 alch value
        assertEquals(-50, AlchCast.price(TS, 1000, 1_200, 1_150L, null, 100).profit);
    }
}
