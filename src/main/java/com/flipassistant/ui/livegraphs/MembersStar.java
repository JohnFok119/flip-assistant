package com.flipassistant.ui.livegraphs;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;

/** The members star drawn after a members item's name: a gold five-point star with a dark edge, size px square. */
final class MembersStar implements Icon {

    private static final Color FILL = LiveGraphsTheme.GOLD;
    private static final Color EDGE = new Color(0x5a3d00);

    private final int size;

    MembersStar(int size) {
        this.size = Math.max(6, size);
    }

    /** The star's outline inside a size x size box at (x, y): ten points, outer and inner radius taking turns. */
    static Path2D.Double shape(double x, double y, double size) {
        double cx = x + size / 2.0;
        double cy = y + size / 2.0 + size * 0.04; // the star sits a touch low so it looks centred
        double outer = size / 2.0;
        double inner = outer * 0.45;
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double r = i % 2 == 0 ? outer : inner;
            double a = -Math.PI / 2 + i * Math.PI / 5;
            double px = cx + r * Math.cos(a);
            double py = cy + r * Math.sin(a);
            if (i == 0) {
                p.moveTo(px, py);
            } else {
                p.lineTo(px, py);
            }
        }
        p.closePath();
        return p;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Path2D.Double star = shape(x, y, size);
            g2.setColor(FILL);
            g2.fill(star);
            g2.setColor(EDGE);
            g2.setStroke(new BasicStroke(Math.max(1f, size / 14f)));
            g2.draw(star);
        } finally {
            g2.dispose();
        }
    }

    @Override
    public int getIconWidth() {
        return size;
    }

    @Override
    public int getIconHeight() {
        return size;
    }
}
