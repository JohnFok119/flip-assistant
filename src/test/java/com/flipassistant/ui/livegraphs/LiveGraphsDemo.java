package com.flipassistant.ui.livegraphs;

import com.flipassistant.engine.Horizon;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionType;
import com.google.gson.Gson;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Paints the Live graphs window, filled by {@link DemoSources}, into a picture. It is in this package because the
 * window's render hook is package-private. It opens a real (never shown) frame, so it needs a desktop session.
 */
public final class LiveGraphsDemo {

    /** The window's size at 100% zoom. */
    static final int WIDTH = 1560;
    static final int HEIGHT = 880;

    private LiveGraphsDemo() {
    }

    /** The invented suggestion shared by the Live graphs and the side panel screenshots. */
    public static Suggestion suggestion() {
        Suggestion s = new Suggestion();
        s.setType(SuggestionType.BUY);
        s.setItemId(207);
        s.setName("Ranarr weed");
        s.setQuantity(1_800);
        s.setPrice(6_341);
        s.setExpectedProfit(58_000.0);
        s.setExpectedDuration(2_700.0);
        s.setMessage("");
        s.setHorizon(Horizon.SWING);
        s.setConfidence(0.78);
        return s;
    }

    /**
     * @param view     the tab to show
     * @param selected the Cards-view tile to open in the side drawer, or 0 for none
     * @param scale    the window's own UI zoom (1.25 matches the launcher's scale setting); the picture grows with it
     */
    public static BufferedImage render(LiveGraphSettings.View view, int selected, double scale) throws Exception {

        LiveGraphSettings settings = new LiveGraphSettings();
        settings.setView(view);
        String settingsText = settings.encode(new Gson());
        PinnedGraphs.Store store = new PinnedGraphs.Store() {
            @Override
            public List<Integer> load(long accountHash) {
                return DemoSources.pinned();
            }

            @Override
            public void save(long accountHash, List<Integer> itemIds) {
            }

            @Override
            public String loadSettings(long accountHash) {
                return settingsText;
            }
        };
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "demo-shots");
            t.setDaemon(true);
            return t;
        });
        LiveGraphsWindow window = new LiveGraphsWindow(new DemoSources(), new PinnedGraphs(store, new Gson()), executor);
        window.onSuggestion(suggestion());
        final JFrame[] frame = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> frame[0] = window.openForRender());
        SwingUtilities.invokeAndWait(() -> {
            try {
                Method zoom = LiveGraphsWindow.class.getDeclaredMethod("setScale", double.class, boolean.class);
                zoom.setAccessible(true);
                zoom.invoke(window, scale, false);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        settle();
        BufferedImage[] out = new BufferedImage[1];
        SwingUtilities.invokeAndWait(() -> {
            JFrame f = frame[0];
            f.pack();
            int w = (int) Math.round(WIDTH * scale);
            int h = (int) Math.round(height(view) * scale);
            f.setSize(w, h);
            f.validate();
            out[0] = paint(f.getContentPane(), w, h);
        });
        SwingUtilities.invokeAndWait(() -> frame[0].dispose());
        executor.shutdownNow();
        return out[0];
    }

    /** Lets the background loads finish and their answers land on the Swing thread. */
    private static void settle() throws Exception {
        for (int i = 0; i < 8; i++) {
            Thread.sleep(250);
            SwingUtilities.invokeAndWait(() -> { });
        }
    }

    /** Tabs with less to show get a shorter picture (at 100% zoom). */
    private static int height(LiveGraphSettings.View view) {
        switch (view) {
            case LIST:
                return 530;
            default:
                return HEIGHT;
        }
    }

    static BufferedImage paint(java.awt.Container c, int width, int height) {
        c.setSize(width, height);
        layoutAll(c);
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        c.printAll(g);
        g.dispose();
        return img;
    }

    private static void layoutAll(java.awt.Container c) {
        c.doLayout();
        for (java.awt.Component child : c.getComponents()) {
            if (child instanceof java.awt.Container) {
                layoutAll((java.awt.Container) child);
            }
        }
    }
}
