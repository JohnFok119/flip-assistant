package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.UiScale;

import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Image;

/**
 * The side drawer shared by the Cards and List views: chart panel above the quote panel (with the Recent prices).
 * The views pin it to the window's height; when its content is taller than that, it scrolls inside the drawer only.
 * Swing thread only.
 */
final class SideDrawer extends JPanel {

    static final int WIDTH = 400;

    private final ChartPanel chartPanel;
    private final QuotePanel quotePanel;
    private final BorderLayout columnLayout = new BorderLayout(0, 8);
    private double scale = UiScale.DEFAULT;

    SideDrawer(Image coinIcon, Runnable onClose) {
        setOpaque(false);
        setLayout(new BorderLayout());
        chartPanel = new ChartPanel(coinIcon, onClose);
        quotePanel = new QuotePanel(coinIcon);
        JPanel column = new JPanel(columnLayout);
        column.setOpaque(false);
        column.add(chartPanel, BorderLayout.NORTH);
        column.add(quotePanel, BorderLayout.CENTER);
        TrackWidthPanel holder = new TrackWidthPanel();
        holder.add(column, BorderLayout.NORTH);
        JScrollPane scroll = TrackWidthPanel.scrollPane(holder, LiveGraphsTheme.BG);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        add(scroll, BorderLayout.CENTER);
        setVisible(false);
    }

    /** Every width, font and distance multiplies by the window's UI scale; the view shows the item again after. */
    void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        columnLayout.setVgap(UiScale.px(8, scale));
        chartPanel.setScale(scale);
        quotePanel.setScale(scale);
        revalidate();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(UiScale.px(WIDTH, scale), super.getPreferredSize().height);
    }

    /** Shows the model, or hides the drawer for null. */
    void show(TileModel m, LiveChart.Style style, boolean volume, boolean offerLine) {
        setVisible(m != null);
        if (m != null) {
            fill(chartPanel, quotePanel, m, style, volume, offerLine);
        }
    }

    /** Feeds one chart panel and one quote panel from a model (shared with the Watchlist view). */
    static void fill(ChartPanel chartPanel, QuotePanel quotePanel, TileModel m, LiveChart.Style style, boolean volume,
                     boolean offerLine) {
        chartPanel.chart().setLoading(m.loading);
        chartPanel.setStyle(style);
        chartPanel.setShowVolume(volume);
        chartPanel.show(m.icon, m.name, m.status, m.points, m.range, QuoteData.volumeLastHour(m.points));
        if (offerLine && m.offerSide != null) {
            chartPanel.chart().setOffer(m.offerSide, m.offerRemaining, m.offerPrice);
        } else if (offerLine && m.suggestedPrice > 0) {
            chartPanel.chart().setSuggested(m.suggestedPrice);
        } else {
            chartPanel.chart().setOffer(null, 0, 0);
        }
        quotePanel.setHeading(m.icon, m.name);
        quotePanel.update(m.itemId, m.high, m.low, m.limit,
                QuoteData.volumeLastHour(m.points), m.offerInfo, QuoteData.recent(m.points, 14), m.alchEach);
    }
}
