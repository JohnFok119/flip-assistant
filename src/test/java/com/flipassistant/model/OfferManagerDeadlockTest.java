package com.flipassistant.model;

import com.flipassistant.controller.Persistance;
import com.google.gson.Gson;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.client.util.Filepath;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;

/** saveAll on one thread while executor saves run must never deadlock (lock order: this vs the file). */
public class OfferManagerDeadlockTest {

    private static final long ACC = 7L;

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final Gson gson = RuneLiteAPI.GSON;
    private ScheduledExecutorService executor;

    @Before
    public void setUp() {
        executor = Executors.newScheduledThreadPool(4);
    }

    @After
    public void tearDown() {
        executor.shutdownNow();
    }

    private static SavedOffer offer(int sold) {
        SavedOffer o = new SavedOffer();
        o.setItemId(4151);
        o.setState(GrandExchangeOfferState.BUYING);
        o.setTotalQuantity(100000);
        o.setQuantitySold(sold);
        o.setPrice(900);
        o.setSpent(900L * sold);
        return o;
    }

    @Test(timeout = 60000)
    public void saveAllAndExecutorSavesDoNotDeadlock() throws Exception {
        Filepath dir = Filepath.Unchecked.getRooted(folder.getRoot().toPath());
        OfferManager manager = new OfferManager(new Persistance(gson, dir), gson, executor);
        Future<?> saver = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        }).submit(() -> {
            for (int i = 0; i < 300; i++) {
                manager.saveAll();
            }
        });
        for (int i = 1; i <= 300; i++) {
            manager.saveOffer(ACC, i % 8, offer(i));
        }
        saver.get(30, TimeUnit.SECONDS);
        executor.shutdown();
        assertEquals(true, executor.awaitTermination(30, TimeUnit.SECONDS));
        manager.saveAll();
        for (int slot = 0; slot < 8; slot++) {
            assertEquals(manager.loadOffer(ACC, slot), new OfferManager(new Persistance(gson, dir), gson, executor).loadOffer(ACC, slot));
        }
    }
}
