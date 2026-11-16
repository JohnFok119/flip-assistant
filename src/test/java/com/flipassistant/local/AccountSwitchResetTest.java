package com.flipassistant.local;

import com.flipassistant.engine.Horizon;
import com.flipassistant.engine.SkipKey;
import com.flipassistant.engine.SuggestionType;
import com.flipassistant.prices.PriceStore;
import com.google.gson.Gson;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Skips, the last computation and Next up belong to one account; the tracker ignores the logged-out account hash. */
public class AccountSwitchResetTest {

    private static final long NOW = 1_000_000L;
    private static final long ACC_A = 111L;
    private static final long ACC_B = 222L;
    private static final int WHIP = 4151;

    private EngineAdapter adapter;

    @Before
    public void setUp() {
        // the constructor only stores its arguments; the switch logic touches none of them
        adapter = new EngineAdapter(new PriceStore(), null, null, null, null, null);
    }

    private void fillState() {
        adapter.skip(new SkipKey(SuggestionType.BUY, WHIP, -1), NOW);
        adapter.lastComputation = new EngineAdapter.Computation(1, NOW, null, null, null, 5);
        adapter.nextUp = Collections.singletonList(new NextUpEntry(WHIP, "Abyssal whip", 10, 900, 1000, 0.5, 0.8, Horizon.QUICK));
    }

    @Test
    public void switchingToAnotherAccountClearsSkipsLastComputationAndNextUp() {
        adapter.switchAccount(ACC_A);
        fillState();
        assertEquals(1, adapter.activeSkips(NOW).size());

        adapter.switchAccount(ACC_B);

        assertTrue(adapter.activeSkips(NOW).isEmpty());
        assertNull(adapter.getLastComputation());
        assertTrue(adapter.getNextUp().isEmpty());
    }

    @Test
    public void stayingOnTheSameAccountKeepsEverything() {
        adapter.switchAccount(ACC_A);
        fillState();

        adapter.switchAccount(ACC_A);

        assertEquals(1, adapter.activeSkips(NOW).size());
        assertNotNull(adapter.getLastComputation());
        assertEquals(1, adapter.getNextUp().size());
    }

    @Test
    public void theFirstAccountEverSeenKeepsTheSkipsMadeBeforeIt() {
        fillState();
        adapter.switchAccount(ACC_A);
        assertEquals(1, adapter.activeSkips(NOW).size());
    }

    @Test
    public void loggingOutDropsTheLastComputationButKeepsTheSkips() {
        adapter.switchAccount(ACC_A);
        fillState();

        adapter.clearComputation(); // LOGIN_SCREEN

        assertNull(adapter.getLastComputation());
        assertTrue(adapter.getNextUp().isEmpty());
        assertEquals(1, adapter.activeSkips(NOW).size());
    }

    @Test
    public void theTrackerIgnoresTheLoggedOutAccountHash() {
        LocalTradeTracker tracker = new LocalTradeTracker(new Gson());
        tracker.recordBuy(-1L, WHIP, 10, 9_000, NOW);
        tracker.recordBuy(0L, WHIP, 10, 9_000, NOW);
        assertTrue(tracker.holdings(-1L).isEmpty());
        assertTrue(tracker.holdings(0L).isEmpty());
        assertTrue(tracker.buyLimitUsage(-1L).isEmpty());

        tracker.recordBuy(ACC_A, WHIP, 10, 9_000, NOW);
        tracker.recordSell(-1L, WHIP, 10);
        assertEquals(10, tracker.holdings(ACC_A).get(0).quantity);
        assertFalse(LocalTradeTracker.isUsableAccount(-1L));
        assertTrue(LocalTradeTracker.isUsableAccount(ACC_A));
    }
}
