package com.flipassistant.local;

import com.flipassistant.engine.Holding;
import com.google.gson.Gson;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class LocalTradeTrackerReconcileTest {

    private static final long ACC = 42L;
    private LocalTradeTracker tracker;

    @Before
    public void setUp() {
        tracker = new LocalTradeTracker(new Gson());
    }

    private static Map<Integer, Long> owned(int id, long qty) {
        Map<Integer, Long> m = new HashMap<>();
        m.put(id, qty);
        return m;
    }

    @Test
    public void ownedZeroRemovesHolding() {
        tracker.recordBuy(ACC, 389, 25, 2_500, 1_000L);
        assertEquals(1, tracker.reconcileHeld(ACC, owned(389, 0)));
        assertTrue(tracker.holdings(ACC).isEmpty());
    }

    @Test
    public void ownedAtLeastHeldIsUnchanged() {
        tracker.recordBuy(ACC, 389, 33, 3_300, 1_000L);
        assertEquals(0, tracker.reconcileHeld(ACC, owned(389, 40)));
        List<Holding> h = tracker.holdings(ACC);
        assertEquals(1, h.size());
        assertEquals(33, h.get(0).quantity);
    }

    @Test
    public void partialLowersAndScalesSpent() {
        tracker.recordBuy(ACC, 389, 100, 10_000, 1_000L);
        assertEquals(1, tracker.reconcileHeld(ACC, owned(389, 60)));
        Holding h = tracker.holdings(ACC).get(0);
        assertEquals(60, h.quantity);
        assertEquals(100, h.buyPrice);
        assertTrue(tracker.toJson(ACC).contains("\"heldSpent\":6000"));
    }

    @Test
    public void itemAbsentCountsAsZero() {
        tracker.recordBuy(ACC, 389, 25, 2_500, 1_000L);
        assertEquals(1, tracker.reconcileHeld(ACC, new HashMap<>()));
        assertTrue(tracker.holdings(ACC).isEmpty());
    }

    @Test
    public void unusableAccountChangesNothing() {
        tracker.recordBuy(-1L, 389, 25, 2_500, 1_000L);
        assertEquals(0, tracker.reconcileHeld(-1L, owned(389, 0)));
        tracker.recordBuy(ACC, 389, 25, 2_500, 1_000L);
        assertEquals(0, tracker.reconcileHeld(0L, owned(389, 0)));
        assertEquals(25, tracker.holdings(ACC).get(0).quantity);
    }
}
