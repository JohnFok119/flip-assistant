package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.UiScale;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.AsyncBufferedImage;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.Border;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.RenderingHints;

/** Colors, fonts, the bevelled panel border and the small shared components of the Live graphs window. */
public final class LiveGraphsTheme {

    public static final Color BG = new Color(0x120f0c);
    public static final Color PANEL = new Color(0x231d16);
    public static final Color BEVEL_LIGHT = new Color(0x5a4c39);
    public static final Color BEVEL_DARK = new Color(0x0b0907);
    public static final Color FG = new Color(0xefe4c8);
    public static final Color MUTED = new Color(0xa39477);
    public static final Color TITLE = new Color(0xff981f);
    public static final Color GOLD = new Color(0xffcf3f);
    public static final Color UP = new Color(0x39d353);
    public static final Color DOWN = new Color(0xff4040);
    public static final Color PIN = new Color(0x4fc8ff);
    public static final Color SUGGESTED = new Color(0xffef3a);
    public static final Color RECENT = MUTED;
    public static final Color HI_LINE = new Color(0xf2e2b6);
    public static final Color LO_LINE = new Color(0xb08a52);
    public static final Color YOURS = new Color(0xff981f);
    /** Volume bar colours: the same teal (instant buys) and red (instant sells) as the side panel graph. */
    public static final Color VOLUME_BUY = new Color(0x26A69A);
    public static final Color VOLUME_SELL = new Color(0xEF5350);
    public static final Color GRID = new Color(0x2a2218);
    public static final Color BUY_TINT = new Color(0x2e1a17);
    public static final Color SELL_TINT = new Color(0x15271a);
    public static final Color PILL_TEXT = new Color(0x120f0c);

    private LiveGraphsTheme() {
    }

    public static Font font() {
        return FontManager.getRunescapeFont();
    }

    public static Font boldFont() {
        return FontManager.getRunescapeBoldFont();
    }

    public static Font smallFont() {
        return FontManager.getRunescapeSmallFont();
    }

    /** Base px of the three theme fonts: the RuneScape fonts are 16 px; the small one stands for 12 px and under. */
    static final int FONT_PX = 16;
    static final int SMALL_PX = 12;

    /** The regular font at a window zoom (the same font as {@link #font()} at 1.0). */
    public static Font font(double scale) {
        return UiScale.font(false, FONT_PX, scale);
    }

    public static Font boldFont(double scale) {
        return UiScale.font(true, FONT_PX, scale);
    }

    public static Font smallFont(double scale) {
        return UiScale.font(false, SMALL_PX, scale);
    }

    /** Stone panel border: light bevel on the top and left inner edge, dark on the bottom and right. */
    public static Border bevel() {
        return new BevelBorder();
    }

    /** The up color for a positive move, down for a negative one, muted for none. */
    public static Color moveColor(Double pct) {
        if (pct == null || pct == 0) {
            return MUTED;
        }
        return pct > 0 ? UP : DOWN;
    }

    /** Status names the chips can show, each with its color. */
    public enum Status {
        BUYING("BUYING", UP),
        SELLING("SELLING", DOWN),
        PINNED("PINNED", PIN),
        SUGGESTED("SUGGESTED", Color.decode("0xffef3a")),
        NEXT_UP("NEXT UP", Color.decode("0xa39477")),
        FLIPPED("FLIPPED", Color.decode("0xa39477"));

        public final String label;
        public final Color color;

        Status(String label, Color color) {
            this.label = label;
            this.color = color;
        }
    }

    /** Orange heading label with a 1 px black shadow. */
    public static class ShadowLabel extends JLabel {
        public ShadowLabel(String text) {
            this(text, UiScale.DEFAULT);
        }

        public ShadowLabel(String text, double scale) {
            super(text);
            setForeground(TITLE);
            setFont(boldFont(scale));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            Insets in = getInsets();
            int y = in.top + fm.getAscent();
            g2.setColor(Color.BLACK);
            g2.drawString(getText(), in.left + 1, y + 1);
            g2.setColor(getForeground());
            g2.drawString(getText(), in.left, y);
            g2.dispose();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            Insets in = getInsets();
            return new Dimension(fm.stringWidth(getText()) + in.left + in.right + 1, fm.getHeight() + in.top + in.bottom + 1);
        }
    }

    /** Panel header: orange title, optional count, spacer, then the extra component on the right. */
    public static JComponent panelHeader(String title, String count, Component right) {
        return panelHeader(title, count, right, UiScale.DEFAULT);
    }

    /** Same at a window zoom. */
    public static JComponent panelHeader(String title, String count, Component right, double scale) {
        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.add(new ShadowLabel(title, scale));
        if (count != null && !count.isEmpty()) {
            row.add(Box.createHorizontalStrut(UiScale.px(6, scale)));
            JLabel c = new JLabel(count);
            c.setForeground(MUTED);
            c.setFont(smallFont(scale));
            row.add(c);
        }
        row.add(Box.createHorizontalGlue());
        if (right != null) {
            row.add(right);
        }
        row.setBorder(BorderFactory.createEmptyBorder(0, 0, UiScale.px(4, scale), 0));
        return row;
    }

    /** A panel with the stone background and bevel. */
    public static JPanel panel() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(PANEL);
        p.setBorder(BorderFactory.createCompoundBorder(bevel(), BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        return p;
    }

    /** Small square dot in the color. */
    public static class Dot extends JComponent {
        private Color color;

        public Dot(Color color) {
            this(color, UiScale.DEFAULT);
        }

        public Dot(Color color, double scale) {
            this.color = color;
            Dimension d = new Dimension(UiScale.px(8, scale), UiScale.px(8, scale));
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        public void setColor(Color c) {
            this.color = c;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(color);
            g.fillRect(0, 0, getWidth(), getHeight());
        }
    }

    /** Flat colored text chip: the text in the color on a faint tint of it with a 1 px edge. */
    public static class Chip extends JComponent {
        private String text;
        private Color color;
        private final double scale;

        public Chip(String text, Color color) {
            this(text, color, UiScale.DEFAULT);
        }

        public Chip(String text, Color color, double scale) {
            this.text = text;
            this.color = color;
            this.scale = scale;
            setFont(smallFont(scale));
        }

        public Chip(Status status) {
            this(status.label, status.color);
        }

        public Chip(Status status, double scale) {
            this(status.label, status.color, scale);
        }

        public void set(String text, Color color) {
            this.text = text;
            this.color = color;
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(text) + UiScale.px(10, scale), fm.getHeight() + UiScale.px(2, scale));
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 40));
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setColor(color);
            g2.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, UiScale.px(5, scale), (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }

    /** The gold "ALCH +1,234 ea" chip with its tooltip; null when the alch profit is null (no note). */
    public static JComponent alchChip(Long alchEach, Long flipEach) {
        return alchChip(alchEach, flipEach, UiScale.DEFAULT);
    }

    /** Same at a window zoom. */
    public static JComponent alchChip(Long alchEach, Long flipEach, double scale) {
        if (alchEach == null) {
            return null;
        }
        Chip chip = new Chip(AlchNote.chipText(alchEach), GOLD, scale);
        chip.setToolTipText(AlchNote.tooltip(alchEach, flipEach));
        return chip;
    }

    /** Solid green or red pill with dark text and an arrow ("▲ 1.2%"). */
    public static class ChangePill extends JComponent {
        private Double pct;
        private final double scale;

        public ChangePill(Double pct) {
            this(pct, UiScale.DEFAULT);
        }

        public ChangePill(Double pct, double scale) {
            this.pct = pct;
            this.scale = scale;
            setFont(boldFont(scale));
        }

        public void set(Double pct) {
            this.pct = pct;
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(LiveFmt.pillText(pct)) + UiScale.px(10, scale), fm.getHeight() + UiScale.px(2, scale));
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(moveColor(pct));
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 2, 2);
            g2.setColor(PILL_TEXT);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(LiveFmt.pillText(pct), UiScale.px(5, scale), (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }

    /** The gp coin: the item sprite when given, else a drawn gold disc. */
    public static class Coin extends JComponent {
        private final Image icon;
        private final int size;

        public Coin(Image icon, int size) {
            this.icon = icon;
            this.size = size;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
            setMaximumSize(new Dimension(size, size));
            if (icon instanceof AsyncBufferedImage) {
                ((AsyncBufferedImage) icon).onLoaded(this::repaint);
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            if (icon != null) {
                g2.drawImage(icon, 0, 0, size, size, null);
            } else {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(GOLD);
                g2.fillOval(1, 1, size - 2, size - 2);
                g2.setColor(new Color(0xb08a1f));
                g2.drawOval(1, 1, size - 3, size - 3);
            }
            g2.dispose();
        }
    }

    /** An item picture in a square box, kept in aspect; repaints when a late-loading picture arrives. */
    public static class ItemIcon extends JComponent {
        private final Image icon;
        private final int size;

        public ItemIcon(Image icon, int size) {
            this.icon = icon;
            this.size = size;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
            setMaximumSize(new Dimension(size, size));
            if (icon instanceof AsyncBufferedImage) {
                ((AsyncBufferedImage) icon).onLoaded(this::repaint);
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (icon == null) {
                return;
            }
            int w = icon.getWidth(null);
            int h = icon.getHeight(null);
            if (w <= 0 || h <= 0) {
                return;
            }
            double k = Math.min((double) size / w, (double) size / h);
            int dw = Math.max(1, (int) Math.round(w * k));
            int dh = Math.max(1, (int) Math.round(h * k));
            g.drawImage(icon, (size - dw) / 2, (size - dh) / 2, dw, dh, null);
        }
    }

    /** Progress bar for an offer: filled share in the color on a dark track. */
    public static class FillBar extends JComponent {
        private int pct;
        private Color color;

        public FillBar(int pct, Color color) {
            this(pct, color, UiScale.DEFAULT);
        }

        public FillBar(int pct, Color color, double scale) {
            this.pct = pct;
            this.color = color;
            setPreferredSize(new Dimension(UiScale.px(80, scale), UiScale.px(6, scale)));
        }

        public void set(int pct, Color color) {
            this.pct = pct;
            this.color = color;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(BG);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(color);
            g.fillRect(0, 0, getWidth() * Math.max(0, Math.min(100, pct)) / 100, getHeight());
        }
    }

    /** The fill row: "1,054 / 4,160", the bar and "25%". */
    public static JComponent fillRow(long filled, long quantity, Color color) {
        return fillRow(filled, quantity, color, UiScale.DEFAULT);
    }

    /** Same at a window zoom. */
    public static JComponent fillRow(long filled, long quantity, Color color, double scale) {
        int pct = LiveFmt.fillPct(filled, quantity);
        JPanel row = new JPanel(new BorderLayout(UiScale.px(6, scale), 0));
        row.setOpaque(false);
        JLabel left = new JLabel(LiveFmt.fillText(filled, quantity));
        left.setForeground(FG);
        left.setFont(smallFont(scale));
        JLabel right = new JLabel(pct + "%");
        right.setForeground(MUTED);
        right.setFont(smallFont(scale));
        row.add(left, BorderLayout.WEST);
        row.add(new FillBar(pct, color, scale), BorderLayout.CENTER);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    private static final class BevelBorder implements Border {
        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
            g.setColor(BEVEL_LIGHT);
            g.drawLine(x, y, x + w - 1, y);
            g.drawLine(x, y, x, y + h - 1);
            g.setColor(BEVEL_DARK);
            g.drawLine(x, y + h - 1, x + w - 1, y + h - 1);
            g.drawLine(x + w - 1, y, x + w - 1, y + h - 1);
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(1, 1, 1, 1);
        }

        @Override
        public boolean isBorderOpaque() {
            return true;
        }
    }
}
