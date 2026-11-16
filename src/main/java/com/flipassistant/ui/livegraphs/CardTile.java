package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.UiScale;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Image;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.IntConsumer;

/**
 * One tile of the Cards view: header (dot, name, chip, Expand), quote row (price with coin, change pill, status
 * line), a TILE chart and, for a GE offer, the fill bar. A click anywhere on it selects it. Swing thread only.
 */
final class CardTile extends JPanel {

    static final int ICON_SIZE = 24;
    static final int CHART_HEIGHT = 150;
    static final int CHART_HEIGHT_COMPACT = 80;

    private final int itemId;
    private final Image coinIcon;
    private final LiveChart chart = ChartFactory.create(LiveChart.Mode.TILE);
    private final JPanel top = new JPanel();
    private final JPanel south = new JPanel(new BorderLayout());
    private final MouseAdapter click;
    private final PinControl pinControl;
    private boolean selected;
    private boolean compact;
    private double scale = UiScale.DEFAULT;
    private final BorderLayout layout = new BorderLayout(0, 4);
    private JLabel expandLabel;

    CardTile(int itemId, Image coinIcon, IntConsumer onSelect, PinControl pinControl) {
        super();
        setLayout(layout);
        this.itemId = itemId;
        this.coinIcon = coinIcon;
        this.pinControl = pinControl;
        setBackground(LiveGraphsTheme.PANEL);
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        south.setOpaque(false);
        add(top, BorderLayout.NORTH);
        add(chart, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);
        setCompact(false);
        applyBorder();
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        click = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                onSelect.accept(itemId);
            }
        };
        addMouseListener(click);
        chart.addMouseListener(click);
        PinControl.attach(chart, itemId, pinControl);
        PinControl.attach(this, itemId, pinControl);
    }

    int itemId() {
        return itemId;
    }

    LiveChart chart() {
        return chart;
    }

    void setCompact(boolean compact) {
        this.compact = compact;
        chart.setPreferredSize(new Dimension(px(220), px(compact ? CHART_HEIGHT_COMPACT : CHART_HEIGHT)));
        revalidate();
    }

    private int px(int base) {
        return UiScale.px(base, scale);
    }

    /** Every font, size and distance multiplies by the window's UI scale; the owner calls {@link #update} again after. */
    void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        layout.setVgap(px(4));
        chart.setScale(scale);
        applyBorder();
        setCompact(compact);
    }

    void setSelected(boolean value) {
        if (selected != value) {
            selected = value;
            showExpandText();
            applyBorder();
            repaint();
        }
    }

    /** The open tile's label reads "Close" (gold); the others keep "Expand". */
    private void showExpandText() {
        if (expandLabel != null) {
            expandLabel.setText(selected ? "Close" : "⤢ Expand");
            expandLabel.setForeground(selected ? LiveGraphsTheme.GOLD : LiveGraphsTheme.TITLE);
            expandLabel.setToolTipText(selected ? "Close the chart and quote on the right"
                    : "Open the chart and quote on the right");
        }
    }

    private void applyBorder() {
        setBorder(BorderFactory.createCompoundBorder(
                selected ? BorderFactory.createLineBorder(LiveGraphsTheme.SUGGESTED, 2) : LiveGraphsTheme.bevel(),
                BorderFactory.createEmptyBorder(px(selected ? 4 : 6), px(selected ? 6 : 8), px(selected ? 4 : 6),
                        px(selected ? 6 : 8))));
    }

    /** Shows the model; {@code onExpand} is what the Expand / Close label does. */
    void update(TileModel m, LiveChart.Style style, boolean volume, boolean offerLine, Runnable onExpand) {
        top.removeAll();

        JPanel head = row();
        if (m.icon != null) {
            head.add(new LiveGraphsTheme.ItemIcon(m.icon, px(ICON_SIZE)));
            head.add(Box.createHorizontalStrut(px(6)));
        }
        JLabel name = new JLabel(m.name);
        name.setFont(LiveGraphsTheme.boldFont(scale));
        name.setForeground(LiveGraphsTheme.FG);
        shrinkable(name);
        head.add(name);
        if (m.status != null) {
            head.add(Box.createHorizontalStrut(px(6)));
            head.add(new LiveGraphsTheme.Chip(m.status, scale));
        }
        head.add(Box.createHorizontalGlue());
        if (pinControl != null) {
            head.add(PinControl.toggle(itemId, m.pinned, px(16), pinControl));
            head.add(Box.createHorizontalStrut(px(6)));
        }
        JLabel expand = new JLabel("⤢ Expand");
        expand.setFont(LiveGraphsTheme.smallFont(scale));
        expandLabel = expand;
        showExpandText();
        head.add(expand);
        top.add(head);

        long[] o = QuoteData.ohlc(ChartMath.window(m.points, m.range.seconds));
        JPanel quote = row();
        if (o != null) {
            quote.add(new LiveGraphsTheme.Coin(coinIcon, px(14)));
            quote.add(Box.createHorizontalStrut(px(4)));
            JLabel price = new JLabel(LiveFmt.gp(o[3]));
            price.setFont(LiveGraphsTheme.boldFont(scale));
            price.setForeground(LiveGraphsTheme.FG);
            quote.add(price);
            quote.add(Box.createHorizontalStrut(px(6)));
            quote.add(new LiveGraphsTheme.ChangePill(LiveFmt.changePct(o[0], o[3]), scale));
        }
        JComponent alch = LiveGraphsTheme.alchChip(m.alchEach, QuoteData.marginAfterTax(m.high, m.low, m.itemId), scale);
        if (alch != null) {
            quote.add(Box.createHorizontalStrut(px(6)));
            quote.add(alch);
        }
        quote.add(Box.createHorizontalStrut(px(8)));
        JLabel line = new JLabel(m.statusLine);
        line.setFont(LiveGraphsTheme.smallFont(scale));
        line.setForeground(LiveGraphsTheme.MUTED);
        shrinkable(line);
        quote.add(line);
        quote.add(Box.createHorizontalGlue());
        top.add(quote);

        chart.setLoading(m.loading);
        chart.setStyle(style);
        chart.setShowVolume(volume);
        chart.setRange(m.range);
        chart.setPoints(m.points);
        if (offerLine && m.offerSide != null) {
            chart.setOffer(m.offerSide, m.offerRemaining, m.offerPrice);
        } else if (offerLine && m.suggestedPrice > 0) {
            chart.setSuggested(m.suggestedPrice);
        } else {
            chart.setOffer(null, 0, 0);
        }

        south.removeAll();
        if (m.offerSide != null && m.offerQuantity > 0) {
            south.add(LiveGraphsTheme.fillRow(m.offerFilled, m.offerQuantity,
                    "BUY".equals(m.offerSide) ? LiveGraphsTheme.UP : LiveGraphsTheme.DOWN, scale));
        }

        expand.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                onExpand.run();
                e.consume();
            }
        });
        expand.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        listen(top, expand);
        PinControl.attach(top, itemId, pinControl);
        listen(south, null);
        revalidate();
        repaint();
    }

    /** Lets a label give up width (its text is cut) so a row never grows wider than the column. */
    private static void shrinkable(JLabel l) {
        l.setMinimumSize(new Dimension(0, l.getPreferredSize().height));
    }

    private static JPanel row() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    /** Puts the click listener on every part of a freshly built row, except the one with its own click. */
    private void listen(JComponent root, Component skip) {
        for (Component c : root.getComponents()) {
            if (c == skip) {
                continue;
            }
            c.addMouseListener(click);
            if (c instanceof JComponent) {
                listen((JComponent) c, skip);
            }
        }
    }
}
