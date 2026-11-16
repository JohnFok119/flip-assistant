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
import java.awt.GridLayout;
import java.awt.Image;
import java.util.List;

/**
 * Right-hand quote panel: instant buy and sell boxes, margin after tax, buy limit and 1h volume, the player's offer
 * (or the suggested buy) with its fill bar, and the Recent prices table. Swing thread only; fed with {@link #update}.
 */
public class QuotePanel extends JPanel {

    /** What the offer box shows; null side hides the box. */
    public static final class OfferInfo {
        final String title;
        final long price;
        final long filled;
        final long quantity;
        final Long expectedProfit;
        final boolean buy;

        public OfferInfo(String title, long price, long filled, long quantity, Long expectedProfit, boolean buy) {
            this.title = title;
            this.price = price;
            this.filled = filled;
            this.quantity = quantity;
            this.expectedProfit = expectedProfit;
            this.buy = buy;
        }
    }

    private final Image coinIcon;
    private boolean prominent;
    private Image headingIcon;
    private String headingName;
    private double scale = UiScale.DEFAULT;

    public QuotePanel(Image coinIcon) {
        this.coinIcon = coinIcon;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(LiveGraphsTheme.PANEL);
        applyBorder();
    }

    private int px(int base) {
        return UiScale.px(base, scale);
    }

    private void applyBorder() {
        if (prominent) {
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0x8a6a1f), 2),
                    BorderFactory.createCompoundBorder(LiveGraphsTheme.bevel(),
                            BorderFactory.createEmptyBorder(px(8), px(10), px(8), px(10)))));
        } else {
            setBorder(BorderFactory.createCompoundBorder(LiveGraphsTheme.bevel(),
                    BorderFactory.createEmptyBorder(px(6), px(8), px(6), px(8))));
        }
    }

    /** Every font and distance multiplies by the window's UI scale; the owner calls {@link #update} again after. */
    void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        applyBorder();
    }

    /** Stronger look for the Watchlist view: gold frame, item icon and name header, larger buy and sell numbers. */
    public void setProminent(boolean on) {
        this.prominent = on;
        if (on) {
            applyBorder();
            setBackground(new Color(0x211a12));
        }
    }

    /** The item shown in the prominent header; used only when {@link #setProminent} is on. Set before {@link #update}. */
    public void setHeading(Image icon, String name) {
        this.headingIcon = icon;
        this.headingName = name;
    }

    private JComponent heading() {
        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        if (headingIcon != null) {
            row.add(new LiveGraphsTheme.ItemIcon(headingIcon, px(32)));
            row.add(Box.createHorizontalStrut(px(8)));
        }
        LiveGraphsTheme.ShadowLabel name = new LiveGraphsTheme.ShadowLabel(headingName == null ? "Quote" : headingName, scale);
        name.setFont(UiScale.font(true, 22, scale));
        row.add(name);
        row.add(Box.createHorizontalGlue());
        JLabel quote = new JLabel("Quote");
        quote.setForeground(LiveGraphsTheme.MUTED);
        quote.setFont(LiveGraphsTheme.smallFont(scale));
        row.add(quote);
        JPanel box = new JPanel(new BorderLayout());
        box.setOpaque(false);
        box.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(0x8a6a1f)),
                BorderFactory.createEmptyBorder(0, 0, px(6), 0)));
        box.add(row, BorderLayout.CENTER);
        return box;
    }

    /**
     * Rebuilds the panel. {@code high} is the instant-buy price, {@code low} the instant-sell price (either may be
     * null); {@code limit} is null when unknown; {@code offer} is null when there is nothing to show.
     */
    public void update(int itemId, Long high, Long low, Long limit, long volume1h, OfferInfo offer, List<QuoteData.Row> recent) {
        update(itemId, high, low, limit, volume1h, offer, recent, null);
    }

    /** Same, with a "High alch" line when {@code alchEach} (profit of one cast that beats the flip) is not null. */
    public void update(int itemId, Long high, Long low, Long limit, long volume1h, OfferInfo offer,
                       List<QuoteData.Row> recent, Long alchEach) {
        removeAll();
        if (prominent) {
            add(heading());
            add(Box.createVerticalStrut(px(8)));
        } else {
            add(LiveGraphsTheme.panelHeader("Quote", null, null, scale));
        }

        JPanel boxes = new JPanel(new GridLayout(1, 2, px(6), 0));
        boxes.setOpaque(false);
        boxes.add(priceBox("Instant buy", high, LiveGraphsTheme.BUY_TINT, LiveGraphsTheme.DOWN));
        boxes.add(priceBox("Instant sell", low, LiveGraphsTheme.SELL_TINT, LiveGraphsTheme.UP));
        add(boxes);
        add(Box.createVerticalStrut(px(6)));

        Long margin = QuoteData.marginAfterTax(high, low, itemId);
        Long tax = QuoteData.taxOn(high, itemId);
        add(line("Margin after tax", margin == null ? "-" : LiveFmt.gp(margin),
                margin == null ? LiveGraphsTheme.MUTED : LiveGraphsTheme.moveColor((double) margin)));
        if (alchEach != null) {
            JComponent alch = line("High alch beats the flip", "+" + LiveFmt.gp(alchEach) + " ea", LiveGraphsTheme.GOLD);
            alch.setToolTipText(AlchNote.tooltip(alchEach, margin));
            add(alch);
        }
        add(line("GE tax 2%", tax == null ? "-" : LiveFmt.gp(tax), LiveGraphsTheme.FG));
        add(line("Buy limit", limit == null ? "-" : LiveFmt.gp(limit), LiveGraphsTheme.FG));
        add(line("Volume 1h", LiveFmt.gpShort(volume1h), LiveGraphsTheme.FG));

        if (offer != null) {
            add(Box.createVerticalStrut(px(6)));
            add(offerBox(offer));
        }

        add(Box.createVerticalStrut(px(6)));
        add(LiveGraphsTheme.panelHeader("Recent prices", null, null, scale));
        add(recentTable(recent));
        revalidate();
        repaint();
    }

    private JComponent priceBox(String title, Long price, Color tint, Color edge) {
        JPanel box = new JPanel(new BorderLayout());
        box.setBackground(tint);
        box.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(edge, prominent ? 2 : 1),
                BorderFactory.createEmptyBorder(px(prominent ? 6 : 3), px(6), px(prominent ? 6 : 3), px(6))));
        JLabel t = new JLabel(title);
        t.setForeground(prominent ? LiveGraphsTheme.FG : LiveGraphsTheme.MUTED);
        t.setFont(LiveGraphsTheme.smallFont(scale));
        JLabel v = new JLabel(price == null ? "-" : LiveFmt.gp(price));
        v.setForeground(LiveGraphsTheme.FG);
        v.setFont(prominent ? UiScale.font(true, 24, scale) : LiveGraphsTheme.boldFont(scale));
        JPanel row = new JPanel(new BorderLayout(px(4), 0));
        row.setOpaque(false);
        row.add(new LiveGraphsTheme.Coin(coinIcon, px(prominent ? 20 : 14)), BorderLayout.WEST);
        row.add(v, BorderLayout.CENTER);
        box.add(t, BorderLayout.NORTH);
        box.add(row, BorderLayout.CENTER);
        return box;
    }

    private JComponent offerBox(OfferInfo o) {
        Color accent = o.buy ? LiveGraphsTheme.UP : LiveGraphsTheme.DOWN;
        JPanel box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBackground(LiveGraphsTheme.BG);
        box.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LiveGraphsTheme.YOURS, 1),
                BorderFactory.createEmptyBorder(px(4), px(6), px(4), px(6))));
        box.add(line(o.title, LiveFmt.gp(o.price), LiveGraphsTheme.YOURS));
        box.add(line("Filled", LiveFmt.fillText(o.filled, o.quantity), LiveGraphsTheme.FG));
        box.add(line("Expected profit", o.expectedProfit == null ? "-" : LiveFmt.gp(o.expectedProfit),
                o.expectedProfit == null ? LiveGraphsTheme.MUTED : LiveGraphsTheme.moveColor((double) o.expectedProfit)));
        box.add(LiveGraphsTheme.fillRow(o.filled, o.quantity, accent, scale));
        return box;
    }

    private JComponent line(String label, String value, Color valueColor) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        JLabel l = new JLabel(label);
        l.setForeground(LiveGraphsTheme.MUTED);
        l.setFont(LiveGraphsTheme.smallFont(scale));
        JLabel v = new JLabel(value);
        v.setForeground(valueColor);
        v.setFont(LiveGraphsTheme.smallFont(scale));
        row.add(l, BorderLayout.WEST);
        row.add(v, BorderLayout.EAST);
        return row;
    }

    private JComponent recentTable(List<QuoteData.Row> rows) {
        JPanel table = new JPanel(new GridLayout(0, 4, px(4), 0));
        table.setOpaque(false);
        for (String h : new String[] {"Time", "High", "Low", "Vol"}) {
            table.add(cell(h, LiveGraphsTheme.MUTED));
        }
        for (QuoteData.Row r : rows) {
            Color hc = r.highMove > 0 ? LiveGraphsTheme.UP : r.highMove < 0 ? LiveGraphsTheme.DOWN : LiveGraphsTheme.FG;
            table.add(cell(LiveFmt.stamp(r.time).substring(6), LiveGraphsTheme.MUTED));
            table.add(cell(r.high == null ? "-" : LiveFmt.gp(r.high), hc));
            table.add(cell(r.low == null ? "-" : LiveFmt.gp(r.low), LiveGraphsTheme.FG));
            table.add(cell(LiveFmt.gpShort(r.volume), LiveGraphsTheme.MUTED));
        }
        return table;
    }

    private JLabel cell(String text, Color color) {
        JLabel c = new JLabel(text);
        c.setForeground(color);
        c.setFont(LiveGraphsTheme.smallFont(scale));
        return c;
    }
}
