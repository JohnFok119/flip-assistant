package com.flipassistant.local;

import com.flipassistant.controller.Persistance;
import com.google.gson.Gson;
import net.runelite.client.util.Filepath;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.HashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ReconcileTriggerTest {

    private static final long ACC = -8140931216963839548L;

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void bankAvailableWithoutAChangeEventStillReconcilesOncePerAccount() {
        ReconcileTrigger t = new ReconcileTrigger();
        assertFalse(t.shouldRun(false, ACC));
        assertTrue(t.shouldRun(true, ACC));
        assertFalse(t.shouldRun(true, ACC));
        t.bankChanged();
        assertTrue(t.shouldRun(true, ACC));
        assertTrue(t.shouldRun(true, ACC + 1));
        assertFalse(t.shouldRun(true, -1L));
    }

    @Test
    public void loweredHeldCountSurvivesSaveAndReload() throws Exception {
        Filepath dir = Filepath.Unchecked.getRooted(folder.getRoot().toPath());
        Persistance persistance = new Persistance(new Gson(), dir);
        ScheduledExecutorService ex = Executors.newSingleThreadScheduledExecutor();
        LocalTradeTracker first = new LocalTradeTracker(persistance, new Gson(), ex);
        first.recordBuy(ACC, 389, 25, 17_950, 1_000L);
        assertEquals(1, first.reconcileHeld(ACC, new HashMap<>()));
        ex.shutdown();
        assertTrue(ex.awaitTermination(10, TimeUnit.SECONDS));
        LocalTradeTracker second = new LocalTradeTracker(persistance, new Gson(), Executors.newSingleThreadScheduledExecutor());
        assertTrue(second.holdings(ACC).isEmpty());
    }
}
