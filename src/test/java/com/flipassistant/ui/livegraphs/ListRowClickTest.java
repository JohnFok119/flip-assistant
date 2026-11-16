package com.flipassistant.ui.livegraphs;

import org.junit.Assume;
import com.google.gson.Gson;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/** A click on a List row opens the shared side drawer for that item, with a chart that has room to draw. */
public class ListRowClickTest {

    static Object get(Class<?> c, Object o, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    static Component deepest(Container c) {
        Component last = c;
        for (Component k : c.getComponents()) {
            if (k instanceof Container && ((Container) k).getComponentCount() > 0) {
                return deepest((Container) k);
            }
            last = k;
        }
        return last;
    }

    @Test
    public void clickingARowOpensTheDrawerWithItsChart() throws Exception {
        Assume.assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        LiveGraphSettings st = new LiveGraphSettings();
        st.setView(LiveGraphSettings.View.LIST);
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
        LiveGraphsWindow w = new LiveGraphsWindow(new DemoSources(), pins, ex);
        JFrame[] fr = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> fr[0] = w.openForRender());
        for (int i = 0; i < 8; i++) {
            Thread.sleep(250);
            SwingUtilities.invokeAndWait(() -> { });
        }
        ListView lv = (ListView) get(LiveGraphsWindow.class, w, "listView");
        javax.swing.JPanel table = (javax.swing.JPanel) get(ListView.class, lv, "table");
        SwingUtilities.invokeAndWait(() -> {
            try {
                fr[0].setSize(1560, 640);
                fr[0].validate();
                LiveGraphsDemo.paint(fr[0].getContentPane(), 1560, 640);
                Component row = null;
                for (Component c : table.getComponents()) {
                    if (c instanceof javax.swing.JPanel && c.getCursor().getType() == java.awt.Cursor.HAND_CURSOR) {
                        row = c;
                        break;
                    }
                }
                Component target = deepest((Container) row); // a label inside the row, as a real click lands
                for (int id : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
                    target.dispatchEvent(new MouseEvent(target, id, System.currentTimeMillis(), 0, 1, 1, 1, false,
                            MouseEvent.BUTTON1));
                }
                assertEquals(DemoSources.WHIP, lv.selectedItem());
                LiveGraphsDemo.paint(fr[0].getContentPane(), 1560, 640);
                SideDrawer drawer = (SideDrawer) get(ListView.class, lv, "drawer");
                assertTrue(drawer.isVisible());
                ChartPanel chart = (ChartPanel) get(SideDrawer.class, drawer, "chartPanel");
                assertTrue("the drawer's chart has room: " + chart.chart().getHeight(), chart.chart().getHeight() >= 200);
                assertTrue("the drawer is pinned to the window area, not squeezed", drawer.getHeight() > 300 && drawer.getHeight() <= 640);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        SwingUtilities.invokeAndWait(() -> fr[0].dispose());
    }
}
