package com.flipassistant.ui.livegraphs;

import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * What the views need to pin and unpin an item, plus the two small controls that use it: the right-click menu
 * ("Pin" / "Unpin") and the pin icon (filled when pinned). Swing thread only.
 */
interface PinControl {

    boolean isPinned(int itemId);

    void setPinned(int itemId, boolean pinned);

    /** The one-entry menu: "Unpin" when the item is pinned, else "Pin". */
    static JPopupMenu menu(int itemId, PinControl control) {
        boolean pinned = control.isPinned(itemId);
        JPopupMenu menu = new JPopupMenu();
        JMenuItem item = new JMenuItem(pinned ? "Unpin" : "Pin");
        item.addActionListener(a -> control.setPinned(itemId, !pinned));
        menu.add(item);
        return menu;
    }

    /** Shows the Pin / Unpin menu for an item at a point of {@code c}. */
    static void showMenu(Component c, int x, int y, int itemId, PinControl control) {
        if (control == null) {
            return;
        }
        menu(itemId, control).show(c, x, y);
    }

    /** Puts the right-click Pin / Unpin menu on {@code root} and every part of it. */
    static void attach(JComponent root, int itemId, PinControl control) {
        if (control == null) {
            return;
        }
        MouseAdapter popup = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                show(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                show(e);
            }

            private void show(MouseEvent e) {
                if (!e.isPopupTrigger()) {
                    return;
                }
                showMenu(e.getComponent(), e.getX(), e.getY(), itemId, control);
                e.consume();
            }
        };
        root.addMouseListener(popup);
        for (Component c : root.getComponents()) {
            if (c instanceof JComponent) {
                attach((JComponent) c, itemId, control);
            }
        }
    }

    /** A small pin icon: filled gold when pinned, an outline when not; a click toggles it. */
    static JComponent toggle(int itemId, boolean pinned, int size, PinControl control) {
        JComponent icon = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color c = pinned ? LiveGraphsTheme.GOLD : LiveGraphsTheme.MUTED;
                g2.setColor(c);
                g2.setStroke(new BasicStroke(Math.max(1f, size / 12f)));
                int head = Math.round(size * 0.55f);
                int hx = (size - head) / 2;
                if (pinned) {
                    g2.fillOval(hx, 1, head, head);
                } else {
                    g2.drawOval(hx, 1, head - 1, head - 1);
                }
                g2.drawLine(size / 2, head, size / 2, size - 1);
                g2.dispose();
            }
        };
        Dimension d = new Dimension(size, size);
        icon.setPreferredSize(d);
        icon.setMinimumSize(d);
        icon.setMaximumSize(d);
        icon.setToolTipText(pinned ? "Unpin" : "Pin");
        icon.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        icon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1) {
                    control.setPinned(itemId, !pinned);
                    e.consume();
                }
            }
        });
        return icon;
    }
}
