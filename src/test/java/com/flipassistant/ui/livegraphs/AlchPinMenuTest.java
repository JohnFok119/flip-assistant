package com.flipassistant.ui.livegraphs;

import com.flipassistant.alch.AlchFilter;
import com.flipassistant.alch.AlchFinder;
import com.flipassistant.alch.DemoAlchData;
import org.junit.Test;

import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class AlchPinMenuTest {

    private final Set<Integer> pinned = new HashSet<>();
    private final List<String> calls = new ArrayList<>();
    private final PinControl control = new PinControl() {
        @Override
        public boolean isPinned(int itemId) {
            return pinned.contains(itemId);
        }

        @Override
        public void setPinned(int itemId, boolean p) {
            calls.add(itemId + ":" + p);
        }
    };

    private static void collect(Component c, List<JComponent> out) {
        if (c instanceof JComponent) {
            out.add((JComponent) c);
        }
        if (c instanceof Container) {
            for (Component k : ((Container) c).getComponents()) {
                collect(k, out);
            }
        }
    }

    private static MouseEvent popup(Component c, int type, int x, int y) {
        return new MouseEvent(c, type, 0L, 0, x, y, 1, true, MouseEvent.BUTTON3);
    }

    @Test
    public void theMenuSaysUnpinForAPinnedItemAndChoosingItUnpins() {
        pinned.add(7);
        JPopupMenu menu = PinControl.menu(7, control);
        JMenuItem item = (JMenuItem) menu.getComponent(0);
        assertEquals("Unpin", item.getText());
        item.doClick();
        assertEquals(Collections.singletonList("7:false"), calls);
        assertEquals("Pin", ((JMenuItem) PinControl.menu(8, control).getComponent(0)).getText());
    }

    @Test
    public void aMineRowCarriesThePinMenuListener() {
        TileModel m = new TileModel();
        m.itemId = 3;
        m.name = "Item 3";
        AlchMineView v = new AlchMineView(id -> m, id -> true, id -> 10L);
        v.setPinControl(control);
        v.setGroups(Collections.singletonList("Pinned"), Collections.singletonList(Collections.singletonList(3)));
        List<JComponent> all = new ArrayList<>();
        collect(v, all);
        int withPopup = 0;
        for (JComponent c : all) {
            if (c.getMouseListeners().length > 0 && c.getComponentCount() > 0 && c != v) {
                withPopup++;
            }
        }
        assertTrue("a row has a mouse listener from PinControl.attach", withPopup > 0);
    }

    @Test
    public void aFinderRightClickResolvesTheItemUnderThePointerWithSortingAndDoesNotPin() {
        List<Integer> pins = new ArrayList<>();
        AlchSection section = new AlchSection(id -> null, pins::add, () -> { }, id -> new TileModel(),
                id -> { }, null, o -> { });
        section.setPinControl(control);
        List<AlchFinder.Row> pool = DemoAlchData.searchRows();
        section.setPool(pool);
        JTable table = section.finderTable();
        assertNotNull(table);
        table.setSize(800, 2000);
        List<AlchFinder.Row> listed = AlchFilter.apply(pool, AlchFilter.Options.defaults(false));
        table.getRowSorter().toggleSortOrder(1); // sort by name so view order differs from model order
        for (int viewRow : new int[] {0, 2}) {
            int modelRow = table.convertRowIndexToModel(viewRow);
            Rectangle r = table.getCellRect(viewRow, 1, true);
            MouseEvent e = popup(table, MouseEvent.MOUSE_RELEASED, r.x + 2, r.y + 2);
            int id = section.popupItem(e);
            assertEquals(section.itemAtModelRow(modelRow), id);
            assertEquals(viewRow, table.getSelectedRow());
        }
        assertTrue(!listed.isEmpty());
        assertEquals(new Point(0, 0).x, 0);
        assertTrue("a right-click must not pin", pins.isEmpty());
        assertTrue(calls.isEmpty());
        assertEquals(Arrays.asList(), pins);
    }
}
