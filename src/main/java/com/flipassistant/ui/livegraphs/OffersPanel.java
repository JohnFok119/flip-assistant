package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.UiScale;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.util.Collections;
import java.util.List;

/** The Grand Exchange offers panel under the Watchlist: tabs Active, Completed and Cancelled. Swing thread only. */
final class OffersPanel extends JPanel {

    private static final String[] TABS = {"Active", "Completed", "Cancelled"};
    private static final int ROW_HEIGHT = 22;
    private static final int[] ACTIVE_W = {200, 70, 100, 130, 160, 110};
    private static final int[] DONE_W = {200, 120, 90, 100, 100, 110};
    private static final int[] CANCEL_W = {200, 120, 70, 130};

    private final JPanel rows = new JPanel();
    private final JPanel tabBar = new JPanel();
    private int tab;
    private double scale = UiScale.DEFAULT;
    private final BorderLayout layout = new BorderLayout(0, 4);
    private JComponent header;
    private List<OfferRows.Active> active = Collections.emptyList();
    private List<OfferRows.Done> done = Collections.emptyList();
    private List<OfferRows.Cancelled> cancelled = Collections.emptyList();

    OffersPanel() {
        super();
        setLayout(layout);
        setBackground(LiveGraphsTheme.PANEL);
        applyBorder();
        tabBar.setOpaque(false);
        tabBar.setLayout(new BoxLayout(tabBar, BoxLayout.X_AXIS));
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        header = LiveGraphsTheme.panelHeader("Grand Exchange offers", null, tabBar, scale);
        top.add(header, BorderLayout.NORTH);
        add(top, BorderLayout.NORTH);
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(rows, BorderLayout.NORTH);
        add(holder, BorderLayout.CENTER);
        setPreferredSize(new Dimension(10, px(170)));
        rebuild();
    }

    private int px(int base) {
        return UiScale.px(base, scale);
    }

    private void applyBorder() {
        setBorder(BorderFactory.createCompoundBorder(LiveGraphsTheme.bevel(),
                BorderFactory.createEmptyBorder(px(6), px(8), px(6), px(8))));
    }

    /** Every font, row height, column width and distance multiplies by the window's UI scale. */
    void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        layout.setVgap(px(4));
        applyBorder();
        setPreferredSize(new Dimension(10, px(170)));
        Container top = header.getParent();
        top.remove(header);
        header = LiveGraphsTheme.panelHeader("Grand Exchange offers", null, tabBar, scale);
        top.add(header, BorderLayout.NORTH);
        rebuild();
    }

    void setData(List<OfferRows.Active> a, List<OfferRows.Done> d, List<OfferRows.Cancelled> c) {
        active = a == null ? Collections.emptyList() : a;
        done = d == null ? Collections.emptyList() : d;
        cancelled = c == null ? Collections.emptyList() : c;
        rebuild();
    }

    void setCancelled(List<OfferRows.Cancelled> c) {
        cancelled = c == null ? Collections.emptyList() : c;
        rebuild();
    }

    private void rebuild() {
        tabBar.removeAll();
        int[] counts = {active.size(), done.size(), cancelled.size()};
        for (int i = 0; i < TABS.length; i++) {
            final int index = i;
            JLabel l = new JLabel(TABS[i] + " " + counts[i]);
            l.setFont(i == tab ? LiveGraphsTheme.boldFont(scale) : LiveGraphsTheme.font(scale));
            l.setForeground(i == tab ? LiveGraphsTheme.TITLE : LiveGraphsTheme.MUTED);
            l.setBorder(BorderFactory.createEmptyBorder(0, px(8), 0, px(8)));
            l.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            l.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    tab = index;
                    rebuild();
                }
            });
            tabBar.add(l);
        }
        rows.removeAll();
        if (tab == 0) {
            buildActive();
        } else if (tab == 1) {
            buildDone();
        } else {
            buildCancelled();
        }
        revalidate();
        repaint();
    }

    private void buildActive() {
        if (active.isEmpty()) {
            rows.add(note("No active offers"));
            return;
        }
        rows.add(row(ACTIVE_W, new String[] {"Item", "Side", "Price", "Filled", "Progress", "Value"}, null, true));
        for (OfferRows.Active a : active) {
            Color side = a.buy ? LiveGraphsTheme.DOWN : LiveGraphsTheme.UP;
            JPanel r = row(ACTIVE_W, new String[] {a.name, a.buy ? "BUY" : "SELL", LiveFmt.gp(a.price),
                    LiveFmt.fillText(a.filled, a.quantity), "", LiveFmt.gp(a.value)},
                    new Color[] {LiveGraphsTheme.FG, side, LiveGraphsTheme.FG, LiveGraphsTheme.FG, null,
                            LiveGraphsTheme.GOLD}, false);
            JComponent bar = LiveGraphsTheme.fillRow(a.filled, a.quantity, a.buy ? LiveGraphsTheme.DOWN : LiveGraphsTheme.UP, scale);
            bar.setPreferredSize(new Dimension(px(ACTIVE_W[4]), px(ROW_HEIGHT)));
            bar.setMaximumSize(bar.getPreferredSize());
            r.remove(4);
            r.add(bar, 4);
            rows.add(r);
        }
    }

    private void buildDone() {
        if (done.isEmpty()) {
            rows.add(note("No completed flips in the last 3 hours"));
            return;
        }
        rows.add(row(DONE_W, new String[] {"Item", "When (UTC)", "Qty", "Avg buy", "Avg sell", "Profit"}, null, true));
        for (OfferRows.Done d : done) {
            rows.add(row(DONE_W, new String[] {d.name, LiveFmt.stamp(d.time), LiveFmt.gp(d.quantity),
                    LiveFmt.gp(d.avgBuy), LiveFmt.gp(d.avgSell), TileText.signed(d.profit)},
                    new Color[] {LiveGraphsTheme.FG, LiveGraphsTheme.MUTED, LiveGraphsTheme.FG, LiveGraphsTheme.FG,
                            LiveGraphsTheme.FG, LiveGraphsTheme.moveColor((double) d.profit)}, false));
        }
    }

    private void buildCancelled() {
        if (cancelled.isEmpty()) {
            rows.add(note("No cancelled offers logged"));
            return;
        }
        rows.add(row(CANCEL_W, new String[] {"Item", "When (UTC)", "Side", "Filled before cancel"}, null, true));
        for (OfferRows.Cancelled c : cancelled) {
            rows.add(row(CANCEL_W, new String[] {c.name, LiveFmt.stamp(c.time), c.buy ? "BUY" : "SELL",
                    c.filled < 0 ? "-" : LiveFmt.gp(c.filled)},
                    new Color[] {LiveGraphsTheme.FG, LiveGraphsTheme.MUTED,
                            c.buy ? LiveGraphsTheme.DOWN : LiveGraphsTheme.UP, LiveGraphsTheme.FG}, false));
        }
    }

    private JLabel note(String text) {
        JLabel l = new JLabel(text);
        l.setFont(LiveGraphsTheme.font(scale));
        l.setForeground(LiveGraphsTheme.MUTED);
        l.setBorder(BorderFactory.createEmptyBorder(px(8), px(4), px(4), px(4)));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private JPanel row(int[] widths, String[] texts, Color[] colors, boolean head) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, head ? LiveGraphsTheme.BEVEL_LIGHT : LiveGraphsTheme.GRID));
        p.setPreferredSize(new Dimension(10, px(ROW_HEIGHT)));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, px(ROW_HEIGHT)));
        for (int i = 0; i < texts.length; i++) {
            JLabel l = new JLabel(texts[i], i == 0 ? JLabel.LEFT : JLabel.RIGHT);
            l.setFont(head ? LiveGraphsTheme.smallFont(scale) : LiveGraphsTheme.font(scale));
            Color c = head || colors == null ? LiveGraphsTheme.MUTED : colors[i];
            l.setForeground(c == null ? LiveGraphsTheme.FG : c);
            l.setPreferredSize(new Dimension(px(widths[i]), px(ROW_HEIGHT)));
            l.setMaximumSize(l.getPreferredSize());
            l.setBorder(BorderFactory.createEmptyBorder(0, px(4), 0, px(4)));
            p.add(l);
        }
        p.add(Box.createHorizontalGlue());
        return p;
    }
}
