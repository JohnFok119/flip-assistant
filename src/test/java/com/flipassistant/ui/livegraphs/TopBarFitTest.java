package com.flipassistant.ui.livegraphs;

import org.junit.Assume;
import com.google.gson.Gson;
import org.junit.Test;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The Live graphs top bar fits on one row at the player's window width and never clips a control. */
public class TopBarFitTest {

    private static JComponent topBar(JFrame f) {
        java.awt.BorderLayout layout = (java.awt.BorderLayout) f.getContentPane().getLayout();
        return (JComponent) layout.getLayoutComponent(java.awt.BorderLayout.NORTH);
    }

    /** Lays the window out at this size and returns the top bar. */
    private static JComponent layout(double scale, int width) throws Exception {
        PinnedGraphs pins = new PinnedGraphs(new PinnedGraphs.Store() {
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
        LiveGraphsWindow w = new LiveGraphsWindow(new DemoSources(), pins, ex);
        JFrame[] fr = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> fr[0] = w.openForRender());
        SwingUtilities.invokeAndWait(() -> {
            try {
                Method zoom = LiveGraphsWindow.class.getDeclaredMethod("setScale", double.class, boolean.class);
                zoom.setAccessible(true);
                zoom.invoke(w, scale, false);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        for (int i = 0; i < 6; i++) {
            Thread.sleep(250);
            SwingUtilities.invokeAndWait(() -> { });
        }
        JComponent[] bar = new JComponent[1];
        SwingUtilities.invokeAndWait(() -> {
            fr[0].setSize(width, 640);
            fr[0].validate();
            java.awt.image.BufferedImage img = LiveGraphsDemo.paint(fr[0].getContentPane(), width, 640);
            bar[0] = topBar(fr[0]);
            try {
                ImageIO.write(img.getSubimage(0, 0, width, Math.min(200, 640)), "png",
                        new File(System.getProperty("java.io.tmpdir"), "topbar-" + width + ".png"));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        return bar[0];
    }

    private static void assertOneRowNoClip(JComponent bar) {
        int right = bar.getWidth();
        int firstY = -1;
        for (Component c : bar.getComponents()) {
            if (!c.isVisible()) {
                continue;
            }
            assertTrue(c + " is cut off: x=" + c.getX() + " w=" + c.getWidth() + " bar=" + right,
                    c.getX() >= 0 && c.getX() + c.getWidth() <= right);
            assertTrue(c + " is squeezed below its preferred width", c.getWidth() >= c.getMinimumSize().width);
            if (firstY < 0) {
                firstY = c.getY() + c.getHeight() / 2;
            }
        }
        for (Component c : bar.getComponents()) {
            if (c.isVisible()) {
                assertTrue("a control dropped to a second row: " + c, c.getY() <= firstY && firstY <= c.getY() + c.getHeight());
            }
        }
    }

    @Test
    public void oneRowAtTheTypicalWidth() throws Exception {
        Assume.assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        assertOneRowNoClip(layout(1.25, 1780));
    }

    @Test
    public void narrowWidthWrapsCleanly() throws Exception {
        Assume.assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        JComponent bar = layout(1.25, 900);
        for (Component c : bar.getComponents()) {
            if (c.isVisible()) {
                assertTrue(c + " is cut off", c.getX() >= 0 && c.getX() + c.getWidth() <= bar.getWidth());
            }
        }
    }
}
