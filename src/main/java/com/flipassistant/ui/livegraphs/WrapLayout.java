package com.flipassistant.ui.livegraphs;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;

/**
 * A flow layout that starts a new row when the next component does not fit, and reports the height of all its rows.
 * The top bar of the Live graphs window uses it so nothing is cut off at a narrow width or a big window zoom. The
 * width it wraps at is the parent's (the bar's own width may still be from the last layout).
 */
final class WrapLayout extends FlowLayout {

    WrapLayout(int align, int hgap, int vgap) {
        super(align, hgap, vgap);
    }

    @Override
    public Dimension preferredLayoutSize(Container target) {
        return layoutSize(target);
    }

    @Override
    public Dimension minimumLayoutSize(Container target) {
        Dimension d = layoutSize(target);
        d.width = Math.min(d.width, 100);
        return d;
    }

    private Dimension layoutSize(Container target) {
        synchronized (target.getTreeLock()) {
            Container reference = target.getParent() != null && target.getParent().getWidth() > 0
                    ? target.getParent() : target;
            int available = reference.getWidth() > 0 ? reference.getWidth() : Integer.MAX_VALUE;
            Insets insets = target.getInsets();
            int hgap = getHgap();
            int vgap = getVgap();
            int maxRow = available == Integer.MAX_VALUE ? available : available - insets.left - insets.right - hgap * 2;

            int width = 0;
            int height = 0;
            int rowWidth = 0;
            int rowHeight = 0;
            for (Component c : target.getComponents()) {
                if (!c.isVisible()) {
                    continue;
                }
                Dimension d = c.getPreferredSize();
                if (rowWidth > 0 && rowWidth + hgap + d.width > maxRow) {
                    width = Math.max(width, rowWidth);
                    height += (height > 0 ? vgap : 0) + rowHeight;
                    rowWidth = 0;
                    rowHeight = 0;
                }
                rowWidth += (rowWidth > 0 ? hgap : 0) + d.width;
                rowHeight = Math.max(rowHeight, d.height);
            }
            width = Math.max(width, rowWidth);
            height += (height > 0 ? vgap : 0) + rowHeight;
            return new Dimension(width + insets.left + insets.right + hgap * 2,
                    height + insets.top + insets.bottom + vgap * 2);
        }
    }
}
