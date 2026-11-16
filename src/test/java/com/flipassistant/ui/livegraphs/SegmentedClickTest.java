package com.flipassistant.ui.livegraphs;

import org.junit.Test;

import java.awt.Component;
import java.awt.event.MouseEvent;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;

/** The bar's buttons fire on press + release over the button, and never need the (droppable) mouseClicked. */
public class SegmentedClickTest {

    private static void send(Component c, int id, int x, int y) {
        c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(), 0, x, y, 1, false, MouseEvent.BUTTON1));
    }

    @Test
    public void pressAndReleaseOnTheButtonFiresOnceWithoutAClickEvent() {
        AtomicInteger picked = new AtomicInteger(-1);
        Segmented seg = new Segmented(new String[] {"Cards", "List"}, 0, 12, 24, picked::set);
        Component list = seg.getComponent(1);
        list.setSize(60, 24);
        send(list, MouseEvent.MOUSE_PRESSED, 5, 5);
        send(list, MouseEvent.MOUSE_RELEASED, 7, 6); // the pointer drifted a little: AWT would drop mouseClicked
        assertEquals(1, picked.get());
    }

    @Test
    public void releaseOutsideTheButtonDoesNotFire() {
        AtomicInteger picked = new AtomicInteger(-1);
        Segmented seg = new Segmented(new String[] {"Cards", "List"}, 0, 12, 24, picked::set);
        Component list = seg.getComponent(1);
        list.setSize(60, 24);
        send(list, MouseEvent.MOUSE_PRESSED, 5, 5);
        send(list, MouseEvent.MOUSE_RELEASED, 200, 5);
        assertEquals(-1, picked.get());
    }
}
