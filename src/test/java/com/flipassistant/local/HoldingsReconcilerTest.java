package com.flipassistant.local;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HoldingsReconcilerTest {

    @Test
    public void sumsInventoryBankAndSlotsPerItem() {
        Map<Integer, Long> inv = new HashMap<>();
        inv.put(389, 10L);
        Map<Integer, Long> bank = new HashMap<>();
        bank.put(389, 5L);
        Map<Integer, Long> owned = HoldingsReconciler.ownedUnits(inv, bank, Arrays.asList(
                new HoldingsReconciler.GeSlot(389, false, 100, 30),   // sell: 70 remaining
                new HoldingsReconciler.GeSlot(389, true, 50, 20)));   // buy: 20 filled
        assertEquals(Long.valueOf(105), owned.get(389));
    }

    @Test
    public void slotWithItemIdZeroIsIgnored() {
        Map<Integer, Long> owned = HoldingsReconciler.ownedUnits(null, null, Arrays.asList(
                new HoldingsReconciler.GeSlot(0, true, 50, 20)));
        assertTrue(owned.isEmpty());
    }

    @Test
    public void nullsAreEmpty() {
        assertTrue(HoldingsReconciler.ownedUnits(null, null, null).isEmpty());
        Map<Integer, Long> bank = new HashMap<>();
        bank.put(1, 2L);
        Map<Integer, Long> owned = HoldingsReconciler.ownedUnits(null, bank, null);
        assertEquals(Long.valueOf(2), owned.get(1));
        assertFalse(owned.containsKey(2));
    }
}
