package com.flipassistant.ui.livegraphs;

import org.junit.Assume;
import com.google.gson.Gson;
import org.junit.Test;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The "Flip Assistant graph" menu entries call {@link LiveGraphsWindow#showItem}: Watchlist, item pinned and selected. */
public class ShowItemTest {

    @Test
    public void showItemPinsSelectsAndSwitchesToTheWatchlist() throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());
        PinnedGraphs pins = new PinnedGraphs(new PinnedGraphs.Store() {
            @Override
            public List<Integer> load(long accountHash) {
                return DemoSources.pinned();
            }

            @Override
            public void save(long accountHash, List<Integer> itemIds) {
            }

            @Override
            public String loadSettings(long accountHash) {
                return null;
            }
        }, new Gson());
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "show-item-test");
            t.setDaemon(true);
            return t;
        });
        LiveGraphsWindow window = new LiveGraphsWindow(new DemoSources(), pins, executor);
        SwingUtilities.invokeAndWait(window::openForRender);
        for (int i = 0; i < 6; i++) { // let the pins load finish
            Thread.sleep(250);
            SwingUtilities.invokeAndWait(() -> { });
        }
        assertFalse(pins.contains(DemoSources.WHIP));

        SwingUtilities.invokeAndWait(() -> window.showItemOnSwing(DemoSources.WHIP));

        assertTrue(pins.contains(DemoSources.WHIP));
        assertEquals(LiveGraphSettings.View.WATCHLIST, pins.settings().getView());
        Field f = LiveGraphsWindow.class.getDeclaredField("watchlistView");
        f.setAccessible(true);
        assertEquals(DemoSources.WHIP, ((WatchlistView) f.get(window)).selectedItem());
        SwingUtilities.invokeAndWait(window::dispose);
        executor.shutdownNow();
    }
}
