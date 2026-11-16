package com.flipassistant.ui.livegraphs;

import org.junit.Assume;
import com.google.gson.Gson;
import org.junit.Test;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The Cards view's open tile reads "Close" and the drawer stays put while the left side scrolls. */
public class CardsDrawerTest {

    static Object get(Class<?> c, Object o, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private LiveGraphsWindow window;
    private JFrame frame;

    private void open(LiveGraphSettings.View view, int width, int height) throws Exception {
        LiveGraphSettings st = new LiveGraphSettings();
        st.setView(view);
        String text = st.encode(new com.google.gson.Gson());
        PinnedGraphs pins = new PinnedGraphs(new PinnedGraphs.Store() {
            public List<Integer> load(long a) {
                return DemoSources.pinned();
            }

            public void save(long a, List<Integer> i) {
            }

            public String loadSettings(long a) {
                return text;
            }
        }, new Gson());
        ScheduledExecutorService ex = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        });
        window = new LiveGraphsWindow(new DemoSources(), pins, ex);
        SwingUtilities.invokeAndWait(() -> frame = window.openForRender());
        for (int i = 0; i < 8; i++) {
            Thread.sleep(250);
            SwingUtilities.invokeAndWait(() -> { });
        }
        SwingUtilities.invokeAndWait(() -> {
            frame.setSize(width, height);
            frame.validate();
            LiveGraphsDemo.paint(frame.getContentPane(), width, height);
        });
    }

    private static void collect(Container c, Class<? extends Component> type, List<Component> out) {
        for (Component k : c.getComponents()) {
            if (type.isInstance(k)) {
                out.add(k);
            }
            if (k instanceof Container) {
                collect((Container) k, type, out);
            }
        }
    }

    private static void click(Component c) {
        for (int id : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
            c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(), 0, 1, 1, 1, false, MouseEvent.BUTTON1));
        }
    }

    private static JLabel expandLabel(CardTile tile) {
        List<Component> labels = new ArrayList<>();
        collect(tile, JLabel.class, labels);
        for (Component l : labels) {
            String t = ((JLabel) l).getText();
            if (t != null && (t.contains("Expand") || t.equals("Close"))) {
                return (JLabel) l;
            }
        }
        return null;
    }

    @Test
    public void theOpenTileReadsCloseAndClickingItClosesTheDrawer() throws Exception {
        Assume.assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        open(LiveGraphSettings.View.CARDS, 1560, 640);
        CardsView cv = (CardsView) get(LiveGraphsWindow.class, window, "cardsView");
        @SuppressWarnings("unchecked")
        Map<Integer, CardTile> tiles = (Map<Integer, CardTile>) get(CardsView.class, cv, "tiles");
        SwingUtilities.invokeAndWait(() -> {
            CardTile whip = tiles.get(DemoSources.WHIP);
            CardTile other = tiles.get(DemoSources.NATURE_RUNE);
            assertTrue(expandLabel(whip).getText().contains("Expand"));
            click(expandLabel(whip));
            assertEquals(DemoSources.WHIP, cv.selectedItem());
            assertEquals("Close", expandLabel(tiles.get(DemoSources.WHIP)).getText());
            assertTrue(expandLabel(other).getText().contains("Expand"));
            click(expandLabel(tiles.get(DemoSources.WHIP)));
            assertEquals(-1, cv.selectedItem());
            assertTrue(expandLabel(tiles.get(DemoSources.WHIP)).getText().contains("Expand"));
            assertFalse(((javax.swing.JComponent) cv.getComponent(1)).isVisible()
                    && cv.selectedItem() > 0);
        });
    }

    @Test
    public void listPageBelowAFewRowsStaysDarkBrown() throws Exception {
        Assume.assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        open(LiveGraphSettings.View.LIST, 1560, 880);
        java.awt.image.BufferedImage[] img = new java.awt.image.BufferedImage[1];
        SwingUtilities.invokeAndWait(() -> img[0] = LiveGraphsDemo.paint(frame.getContentPane(), 1560, 880));
        int rgb = img[0].getRGB(600, 860) & 0xffffff;
        assertEquals(Integer.toHexString(LiveGraphsTheme.BG.getRGB() & 0xffffff), Integer.toHexString(rgb));
    }

    /** Scrolls the left pane to the bottom and returns {drawer y before, drawer y after, scroll value, drawer height}. */
    private int[] scrollLeftAndMeasure(javax.swing.JScrollPane left, SideDrawer drawer, int w, int h) {
        java.awt.Container content = frame.getContentPane();
        LiveGraphsDemo.paint(content, w, h);
        int before = SwingUtilities.convertPoint(drawer, 0, 0, content).y;
        left.getVerticalScrollBar().setValue(left.getVerticalScrollBar().getMaximum());
        LiveGraphsDemo.paint(content, w, h);
        int after = SwingUtilities.convertPoint(drawer, 0, 0, content).y;
        return new int[] {before, after, left.getVerticalScrollBar().getValue(), drawer.getHeight()};
    }

    @Test
    public void cardsDrawerStaysWhileTheLeftSideScrolls() throws Exception {
        Assume.assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        open(LiveGraphSettings.View.CARDS, 1560, 640);
        CardsView cv = (CardsView) get(LiveGraphsWindow.class, window, "cardsView");
        SideDrawer drawer = (SideDrawer) get(CardsView.class, cv, "drawer");
        @SuppressWarnings("unchecked")
        Map<Integer, CardTile> tiles = (Map<Integer, CardTile>) get(CardsView.class, cv, "tiles");
        int[][] out = new int[1][];
        SwingUtilities.invokeAndWait(() -> {
            click(expandLabel(tiles.get(DemoSources.WHIP)));
            out[0] = scrollLeftAndMeasure(cv.leftScroll(), drawer, 1560, 640);
        });
        assertTrue("the left side scrolled: " + out[0][2], out[0][2] > 0);
        assertEquals("the drawer did not move", out[0][0], out[0][1]);
        assertTrue("the drawer is no taller than the window area: " + out[0][3], out[0][3] <= 640);
    }

    @Test
    public void listDrawerStaysWhileTheTableScrolls() throws Exception {
        Assume.assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        open(LiveGraphSettings.View.LIST, 1560, 420);
        ListView lv = (ListView) get(LiveGraphsWindow.class, window, "listView");
        SideDrawer drawer = (SideDrawer) get(ListView.class, lv, "drawer");
        javax.swing.JPanel table = (javax.swing.JPanel) get(ListView.class, lv, "table");
        int[][] out = new int[1][];
        SwingUtilities.invokeAndWait(() -> {
            for (Component c : table.getComponents()) {
                if (c instanceof javax.swing.JPanel && c.getCursor().getType() == java.awt.Cursor.HAND_CURSOR) {
                    Container row = (Container) c;
                    Component target = row.getComponent(0);
                    for (int id : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED}) {
                        target.dispatchEvent(new MouseEvent(target, id, System.currentTimeMillis(), 0, 1, 1, 1, false,
                                MouseEvent.BUTTON1));
                    }
                    break;
                }
            }
            assertTrue(lv.selectedItem() > 0);
            out[0] = scrollLeftAndMeasure(lv.leftScroll(), drawer, 1560, 420);
        });
        assertTrue("the table scrolled: " + out[0][2], out[0][2] > 0);
        assertEquals("the drawer did not move", out[0][0], out[0][1]);
        assertTrue("the drawer is no taller than the window area: " + out[0][3], out[0][3] <= 420);
    }
}
