package com.flipassistant.ui.livegraphs;

import org.junit.Assume;
import com.google.gson.Gson;
import org.junit.Test;

import javax.swing.JFrame;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.MouseWheelEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Ctrl+wheel zooms the Live graphs window wherever the pointer is, on every tab; a plain wheel never zooms. */
public class ZoomWheelTest {

    private LiveGraphsWindow w;
    private PinnedGraphs pins;
    private JFrame frame;

    private void open() throws Exception {
        pins = new PinnedGraphs(new PinnedGraphs.Store() {
            public List<Integer> load(long a) {
                return DemoSources.pinned();
            }

            public void save(long a, List<Integer> i) {
            }

            public String loadSettings(long a) {
                return null;
            }
        }, new Gson());
        ScheduledExecutorService ex = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        });
        w = new LiveGraphsWindow(new DemoSources(), pins, ex);
        SwingUtilities.invokeAndWait(() -> frame = w.openForRender());
        for (int i = 0; i < 6; i++) {
            Thread.sleep(250);
            SwingUtilities.invokeAndWait(() -> { });
        }
        SwingUtilities.invokeAndWait(() -> {
            frame.setSize(1100, 800);
            frame.setVisible(true);
            frame.validate();
        });
        Thread.sleep(300);
    }

    private double scale() throws Exception {
        Field f = LiveGraphsWindow.class.getDeclaredField("scale");
        f.setAccessible(true);
        return f.getDouble(w);
    }

    private void show(LiveGraphSettings.View v) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                pins.settings().setView(v);
                Method m = LiveGraphsWindow.class.getDeclaredMethod("applyView");
                m.setAccessible(true);
                m.invoke(w);
                frame.validate();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        for (int i = 0; i < 3; i++) {
            Thread.sleep(200);
            SwingUtilities.invokeAndWait(() -> { });
        }
    }

    /** Sends one wheel event to whatever component is deepest at (x, y) of the content pane; returns that component. */
    private Component wheel(int x, int y, int mods, int rotation) throws Exception {
        Component[] hit = new Component[1];
        SwingUtilities.invokeAndWait(() -> {
            java.awt.Container root = frame.getContentPane();
            Component c = SwingUtilities.getDeepestComponentAt(root, x, y);
            hit[0] = c;
            Point p = SwingUtilities.convertPoint(root, x, y, c);
            c.dispatchEvent(new MouseWheelEvent(c, MouseWheelEvent.MOUSE_WHEEL, System.currentTimeMillis(), mods,
                    p.x, p.y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, rotation));
        });
        return hit[0];
    }

    private List<Point> bodyPoints() throws Exception {
        List<Point> pts = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            java.awt.Container root = frame.getContentPane();
            // the page area: the window's own scroll pane, under the top bar
            Component page;
            try {
                Field sf = LiveGraphsWindow.class.getDeclaredField("scroll");
                sf.setAccessible(true);
                page = (Component) sf.get(w);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            Point o = SwingUtilities.convertPoint(page.getParent(), page.getX(), page.getY(), root);
            int w = page.getWidth();
            int h = page.getHeight();
            int top = o.y;
            for (int i = 1; i <= 4; i++) {
                for (int j = 0; j < 5; j++) {
                    pts.add(new Point(o.x + w * i / 5, top + 15 + (h - 30) * j / 4));
                }
            }
            pts.add(new Point(o.x + 20, top + 10));
            pts.add(new Point(o.x + w - 20, top + h - 20));
        });
        return pts;
    }

    /** Fills the High alch list with demo rows and opens the first one, so its card and chart are on the page. */
    private void openAlchRow() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                Field f = LiveGraphsWindow.class.getDeclaredField("alchSection");
                f.setAccessible(true);
                AlchSection a = (AlchSection) f.get(w);
                a.setPool(com.flipassistant.alch.DemoAlchData.searchRows());
                a.clickRow(0);
                frame.validate();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        Thread.sleep(500);
        SwingUtilities.invokeAndWait(() -> frame.validate());
    }

    /** The nearest component at or above c that has a wheel listener (AWT hands the event to it and stops). */
    private static String swallower(Component c) {
        for (Component k = c; k != null; k = k.getParent()) {
            if (k.getMouseWheelListeners().length > 0) {
                return k.getClass().getName() + (k instanceof JScrollPane ? " (scroll pane)" : "");
            }
        }
        StringBuilder chain = new StringBuilder("nobody; chain");
        for (Component k = c; k != null; k = k.getParent()) {
            chain.append(" < ").append(k.getClass().getSimpleName()).append('@').append(k.getY());
        }
        return chain.toString();
    }

    private void checkTab(LiveGraphSettings.View v) throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());
        open();
        show(v);
        if (v == LiveGraphSettings.View.ALCH) {
            openAlchRow();
        }
        StringBuilder bad = new StringBuilder();
        for (Point p : bodyPoints()) {
            double before = scale();
            Component c = wheel(p.x, p.y, InputEvent.CTRL_DOWN_MASK, -1);
            double after = scale();
            if (!(after > before)) {
                bad.append("\n  ").append(p.x).append(',').append(p.y).append(" -> ").append(c.getClass().getName())
                        .append(" swallowed by ").append(swallower(c));
            }
            // put the zoom back so every point starts from the same scale
            wheel(p.x, p.y, InputEvent.CTRL_DOWN_MASK, 1);
        }
        assertEquals("Ctrl+wheel did not zoom on " + v + " at:" + bad, 0, bad.length());
        // a plain wheel never changes the scale
        double before = scale();
        for (Point p : bodyPoints()) {
            wheel(p.x, p.y, 0, 1);
        }
        assertEquals(before, scale(), 0.0);
    }

    @Test
    public void cardsZoomsEverywhere() throws Exception {
        checkTab(LiveGraphSettings.View.CARDS);
    }

    @Test
    public void listZoomsEverywhere() throws Exception {
        checkTab(LiveGraphSettings.View.LIST);
    }

    @Test
    public void watchlistZoomsEverywhere() throws Exception {
        checkTab(LiveGraphSettings.View.WATCHLIST);
    }

    @Test
    public void alchZoomsEverywhere() throws Exception {
        checkTab(LiveGraphSettings.View.ALCH);
    }

    /** A plain wheel still scrolls: the page (or an inner pane) under the pointer moves when it has room to move. */
    @Test
    public void plainWheelStillScrolls() throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());
        open();
        int scrolled = 0;
        for (LiveGraphSettings.View v : LiveGraphSettings.View.values()) {
            show(v);
            List<JScrollPane> panes = new ArrayList<>();
            SwingUtilities.invokeAndWait(() -> collect(frame.getContentPane(), panes));
            for (JScrollPane sp : panes) {
                JScrollBar bar = sp.getVerticalScrollBar();
                int[] c = new int[2];
                SwingUtilities.invokeAndWait(() -> {
                    Point on = SwingUtilities.convertPoint(sp, sp.getWidth() / 2, sp.getHeight() / 2,
                            frame.getContentPane());
                    c[0] = on.x;
                    c[1] = on.y;
                });
                if (bar.getMaximum() - bar.getVisibleAmount() <= 0 || !sp.isShowing()) {
                    continue;
                }
                int before = bar.getValue();
                wheel(c[0], c[1], 0, 1);
                if (bar.getValue() != before) {
                    scrolled++;
                }
            }
        }
        assertTrue("a plain wheel scrolled nothing on any tab", scrolled > 0);
    }

    private static void collect(java.awt.Container c, List<JScrollPane> out) {
        for (Component k : c.getComponents()) {
            if (k instanceof JScrollPane) {
                out.add((JScrollPane) k);
            }
            if (k instanceof java.awt.Container) {
                collect((java.awt.Container) k, out);
            }
        }
    }
}
