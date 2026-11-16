package com.flipassistant.ui.livegraphs;

import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Rectangle;

/**
 * The content of a scroll pane that is as wide as the pane and as tall as it needs. The Cards and List views and the
 * side drawer scroll on their own inside the window; the window's wheel handler finds these panes by
 * {@link #SCROLL_KEY}. Swing thread only.
 */
final class TrackWidthPanel extends JPanel implements Scrollable {

    /** Client property on a scroll pane the window's wheel handler should scroll (the pane's own wheel is off). */
    static final String SCROLL_KEY = "liveGraphsScroll";

    TrackWidthPanel() {
        super(new BorderLayout());
        setOpaque(false);
    }

    /** A scroll pane around {@code content}: vertical bar as needed, no border, wheel handled by the window. */
    static JScrollPane scrollPane(Component content, Color background) {
        JScrollPane pane = new JScrollPane(content, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(null);
        pane.getViewport().setBackground(background);
        pane.getVerticalScrollBar().setUnitIncrement(LiveGraphsWindow.SCROLL_UNIT);
        handOverWheel(pane);
        return pane;
    }

    /**
     * Gives the wheel to the window: the pane's own wheel scrolling is off, and every wheel event over it is passed to
     * its parent, so it reaches the window's handler (plain wheel scrolls this pane, Ctrl+wheel zooms the window).
     * A scroll pane always has the look-and-feel's wheel listener, so without this AWT stops the event at the pane
     * and the window never sees it.
     */
    static void handOverWheel(JScrollPane pane) {
        pane.setWheelScrollingEnabled(false);
        pane.putClientProperty(SCROLL_KEY, Boolean.TRUE);
        pane.addMouseWheelListener(e -> {
            Container parent = pane.getParent();
            if (parent != null) {
                parent.dispatchEvent(SwingUtilities.convertMouseEvent(pane, e, parent));
            }
        });
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return LiveGraphsWindow.SCROLL_UNIT;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return orientation == SwingConstants.VERTICAL ? Math.max(16, visibleRect.height - 40) : 16;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}
