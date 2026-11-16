package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;
import com.flipassistant.ui.UiScale;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Image;
import java.util.List;

/**
 * The big chart panel: header (name, status chip, big price with coin, change pill, Close button), the OHLC strip,
 * the BIG chart and a legend. Swing thread only; fed with {@link #show}.
 */
public class ChartPanel extends JPanel {

    private final LiveChart chart = ChartFactory.create(LiveChart.Mode.BIG);
    private final OhlcStrip strip = new OhlcStrip();
    private final JPanel header = new JPanel();
    private final Image coinIcon;
    private final Runnable onClose;
    private List<Candles.Point> points = java.util.Collections.emptyList();
    private Range range = Range.HOURS_6;
    private boolean bigTitle;
    private int pinItem;
    private boolean pinned;
    private PinControl pinControl;
    private double scale = UiScale.DEFAULT;
    private JComponent legend;

    /** {@code onClose} is null where the panel has no Close button (the Watchlist view). */
    public ChartPanel(Image coinIcon, Runnable onClose) {
        super(new BorderLayout(0, 4));
        this.coinIcon = coinIcon;
        this.onClose = onClose;
        setBackground(LiveGraphsTheme.PANEL);
        applyBorder();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.X_AXIS));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(header, BorderLayout.NORTH);
        top.add(strip, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        add(chart, BorderLayout.CENTER);
        legend = legend(scale);
        add(legend, BorderLayout.SOUTH);
        chart.setHoverListener(strip::setHover);
    }

    private int px(int base) {
        return UiScale.px(base, scale);
    }

    private void applyBorder() {
        setBorder(BorderFactory.createCompoundBorder(LiveGraphsTheme.bevel(),
                BorderFactory.createEmptyBorder(px(6), px(8), px(6), px(8))));
    }

    /**
     * Every font and distance multiplies by the window's UI scale. The owner shows the item again afterwards (the
     * header is rebuilt by {@link #show}).
     */
    void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        ((BorderLayout) getLayout()).setVgap(px(4));
        applyBorder();
        strip.setScale(scale);
        chart.setScale(scale);
        chart.setPreferredSize(new java.awt.Dimension(px(300), px(320)));
        remove(legend);
        legend = legend(scale);
        add(legend, BorderLayout.SOUTH);
        revalidate();
        repaint();
    }

    /** True for a large item name and icon in the header (the Watchlist view); the drawer keeps the small one. */
    public void setBigTitle(boolean big) {
        this.bigTitle = big;
    }

    /** Which item the header's pin icon toggles (big-title panels only); set before {@link #show}. */
    void setPinTarget(int itemId, boolean pinned, PinControl control) {
        this.pinItem = itemId;
        this.pinned = pinned;
        this.pinControl = control;
    }

    public LiveChart chart() {
        return chart;
    }

    public void setStyle(LiveChart.Style style) {
        chart.setStyle(style);
    }

    public void setShowVolume(boolean on) {
        chart.setShowVolume(on);
    }

    /** Shows one item: the header, the strip default and the chart data. */
    public void show(String name, LiveGraphsTheme.Status status, List<Candles.Point> pts, Range range, long volume1h) {
        show(null, name, status, pts, range, volume1h);
    }

    /** Same, with the item's picture at the left of the name (null for none). */
    public void show(Image icon, String name, LiveGraphsTheme.Status status, List<Candles.Point> pts, Range range,
                     long volume1h) {
        this.points = pts == null ? java.util.Collections.emptyList() : pts;
        this.range = range;
        chart.setRange(range);
        chart.setPoints(points);
        long[] o = QuoteData.ohlc(points);
        Double change = o == null ? null : LiveFmt.changePct(o[0], o[3]);
        header.removeAll();
        if (icon != null) {
            header.add(new LiveGraphsTheme.ItemIcon(icon, px(bigTitle ? 40 : 24)));
            header.add(Box.createHorizontalStrut(px(bigTitle ? 10 : 6)));
        }
        LiveGraphsTheme.ShadowLabel title = new LiveGraphsTheme.ShadowLabel(name, scale);
        if (bigTitle) {
            title.setFont(UiScale.font(true, 30, scale));
        }
        header.add(title);
        if (bigTitle && pinControl != null && pinItem > 0) {
            header.add(Box.createHorizontalStrut(px(8)));
            header.add(PinControl.toggle(pinItem, pinned, px(22), pinControl));
        }
        if (status != null) {
            header.add(Box.createHorizontalStrut(px(6)));
            header.add(new LiveGraphsTheme.Chip(status, scale));
        }
        header.add(Box.createHorizontalGlue());
        if (o != null) {
            JLabel price = new JLabel(LiveFmt.gp(o[3]));
            price.setFont(LiveGraphsTheme.boldFont(scale));
            price.setForeground(LiveGraphsTheme.FG);
            header.add(new LiveGraphsTheme.Coin(coinIcon, px(16)));
            header.add(Box.createHorizontalStrut(px(4)));
            header.add(price);
            header.add(Box.createHorizontalStrut(px(6)));
            header.add(new LiveGraphsTheme.ChangePill(change, scale));
        }
        if (onClose != null) {
            JButton close = new JButton("Close");
            close.addActionListener(e -> onClose.run());
            close.setFont(close.getFont().deriveFont(close.getFont().getSize2D() * (float) scale));
            header.add(Box.createHorizontalStrut(px(8)));
            header.add(close);
        }
        strip.setSummary(visiblePoints(), volume1h);
        revalidate();
        repaint();
    }

    private List<Candles.Point> visiblePoints() {
        return ChartMath.window(points, range.seconds);
    }

    private static JComponent legend(double scale) {
        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.add(swatch("Instant buy", LiveGraphsTheme.HI_LINE, scale));
        row.add(Box.createHorizontalStrut(UiScale.px(10, scale)));
        row.add(swatch("Instant sell", LiveGraphsTheme.LO_LINE, scale));
        row.add(Box.createHorizontalStrut(UiScale.px(10, scale)));
        row.add(swatch("Your offer", LiveGraphsTheme.YOURS, scale));
        row.add(Box.createHorizontalStrut(UiScale.px(10, scale)));
        row.add(swatch("Buy volume", LiveGraphsTheme.VOLUME_BUY, scale));
        row.add(Box.createHorizontalStrut(UiScale.px(10, scale)));
        row.add(swatch("Sell volume", LiveGraphsTheme.VOLUME_SELL, scale));
        row.add(Box.createHorizontalGlue());
        return row;
    }

    private static JComponent swatch(String text, Color color, double scale) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        p.add(new LiveGraphsTheme.Dot(color, scale));
        p.add(Box.createHorizontalStrut(UiScale.px(4, scale)));
        JLabel l = new JLabel(text);
        l.setForeground(LiveGraphsTheme.MUTED);
        l.setFont(LiveGraphsTheme.smallFont(scale));
        p.add(l);
        return p;
    }
}
