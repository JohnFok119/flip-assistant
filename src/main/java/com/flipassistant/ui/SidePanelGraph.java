package com.flipassistant.ui;

import com.flipassistant.ui.graph.DataManager;
import com.flipassistant.ui.graph.model.Data;
import com.flipassistant.ui.graph.model.Datapoint;
import com.flipassistant.ui.livegraphs.LiveGraphData;
import net.runelite.client.ui.ColorScheme;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The price graph of the side panel, drawn like a trading app: a header strip (last price, change over the range, the
 * range high and low), a one-line readout of the hovered moment, a price plot with a right-hand price axis and price
 * tags, a volume strip below it, a time axis and a crosshair on hover. The player's own fills are triangles, the
 * pinned slot's offer is a solid line and the current suggestion's buy and sell prices are dashed lines. Range
 * buttons for 1h / 6h / 24h / 7d sit above it.
 *
 * <p>The side panel uses the compact form ({@link #SidePanelGraph()}). The Live graphs window uses the large form
 * ({@code new SidePanelGraph(true)}): no title and range buttons (the card and the window own those), a one-row
 * legend, bigger text, and a plot that takes the size of its component (the volume strip and the price plot keep
 * their proportions, never smaller than {@link #PRICE_HEIGHT} and {@link #VOLUME_HEIGHT}).
 *
 * <p>The price data is the existing graph code's: {@link Data} from the Wiki timeseries, turned into points by
 * {@link DataManager}. Only the drawing is new. The maths is in {@link GraphMath}. Swing thread only.
 */
public class SidePanelGraph extends JPanel {

    /** The span each range button shows. */
    public enum Range {
        HOUR_1("1h", 3600),
        HOURS_6("6h", 6 * 3600),
        HOURS_24("24h", 24 * 3600),
        DAYS_7("7d", 7 * 24 * 3600);

        public final String label;
        public final int seconds;

        Range(String label, int seconds) {
            this.label = label;
            this.seconds = seconds;
        }
    }

    /** The price plot, the gap and the volume strip below it (the volume is about 27% of the plot). */
    public static final int PRICE_HEIGHT = 220;
    public static final int STRIP_GAP = 6;
    /** The smallest the volume strip gets. */
    public static final int VOLUME_HEIGHT = 70;
    private static final int PREFERRED_VOLUME_HEIGHT = 84;
    public static final int PLOT_HEIGHT = PRICE_HEIGHT + STRIP_GAP + PREFERRED_VOLUME_HEIGHT;
    /** The plot of a Live graphs card (price plot, gap and volume strip): the volume strip is 22% of it. */
    public static final int CARD_PLOT_HEIGHT = 260;
    private static final int CARD_VOLUME_PERCENT = 22;
    private static final int CARD_MIN_VOLUME = 36;
    private static final int SIDE_VOLUME_PERCENT = 27;

    /**
     * The text and distances of a chart at a UI scale (the Live graphs window zooms with Ctrl+wheel): every size is
     * its base size times the scale, so a chart is worked out again, never stretched.
     */
    private static final class Metrics {
        final double scale;
        final Font axis;
        final Font tag;
        final Font price;
        final Font change;
        final int lineHeight;
        final int headerHeight;
        final int timeHeight;
        final int fillMarker;
        final int stripGap;
        final int minVolume;
        final int volumePercent;
        final Font label;
        final int axisPad;
        final int tickPad;
        final Stroke lineStroke;
        final Stroke thin;
        final Stroke offerStroke;
        final Stroke dashed;
        final Stroke dotted;
        final Stroke crosshair;

        Metrics(boolean large, double scale) {
            this.scale = scale;
            axis = UiScale.font(false, axisPx(large), scale);
            tag = UiScale.font(true, axisPx(large), scale);
            price = UiScale.font(true, large ? 24 : 20, scale);
            change = UiScale.font(true, large ? 18 : 16, scale);
            lineHeight = lineHeight(large, scale);
            headerHeight = headerHeight(large, scale);
            timeHeight = timeHeight(large, scale);
            fillMarker = UiScale.px(large ? 11 : 9, scale);
            stripGap = UiScale.px(STRIP_GAP, scale);
            minVolume = UiScale.px(large ? CARD_MIN_VOLUME : VOLUME_HEIGHT, scale);
            volumePercent = large ? CARD_VOLUME_PERCENT : SIDE_VOLUME_PERCENT;
            label = UiScale.font(true, large ? 16 : 15, scale);
            axisPad = UiScale.px(12, scale);
            tickPad = UiScale.px(6, scale);
            float s = (float) scale;
            lineStroke = new BasicStroke(1.6f * s);
            thin = new BasicStroke(Math.max(1f, s));
            offerStroke = new BasicStroke(2f * s);
            dashed = new BasicStroke(1.2f * s, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                    new float[]{6f * s, 4f * s}, 0f);
            dotted = new BasicStroke(Math.max(1f, s), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                    new float[]{1f * s, 3f * s}, 0f);
            crosshair = new BasicStroke(Math.max(1f, s), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                    new float[]{3f * s, 3f * s}, 0f);
        }
    }

    private static int axisPx(boolean large) {
        return large ? 16 : 15;
    }

    private static int lineHeight(boolean large, double scale) {
        return UiScale.size(axisPx(large), scale) + UiScale.px(5, scale);
    }

    private static final int LEGEND_PX = 15;

    private static int headerHeight(boolean large, double scale) {
        return UiScale.px(large ? 36 : 30, scale);
    }

    private static int timeHeight(boolean large, double scale) {
        return UiScale.px(large ? 24 : 22, scale);
    }

    /** Height of the header strip, the readout lines and the time axis around the plot, at scale 1. */
    public static int chromeHeight(boolean large, int readoutLines) {
        return chromeHeight(large, readoutLines, UiScale.DEFAULT);
    }

    /** Height of the header strip, the readout lines and the time axis around the plot, at a UI scale. */
    public static int chromeHeight(boolean large, int readoutLines, double scale) {
        return headerHeight(large, scale) + readoutLines * lineHeight(large, scale) + UiScale.px(4, scale)
                + timeHeight(large, scale);
    }

    private static final Color CROSSHAIR = new Color(0x758696);
    private static final Color CROSSHAIR_TAG = new Color(0x4C525E);
    private static final Color HOVER_BOX_BACKGROUND = new Color(16, 20, 26, 217);
    private static final Color VOLUME_BUY = new Color(0x26A69A);
    private static final Color VOLUME_SELL = new Color(0xEF5350);
    /** The player's own offer: a green line for a buy, an orange one for a sell (like the OSRS Wiki chart). */
    private static final Color OFFER_BUY = new Color(0x3FB950);
    private static final Color OFFER_SELL = new Color(0xF0883E);
    private static final Color GRIDLINE = new Color(255, 255, 255, 38);

    private final JLabel title = new JLabel(" ");
    private final JLabel[] rangeLabels = new JLabel[Range.values().length];
    private final boolean large;
    private final Plot plot = new Plot();
    private final List<JLabel> legendLabels = new ArrayList<>();
    private JLabel legendHint;
    private double scale = UiScale.DEFAULT;
    private Metrics metrics;

    private Range range = Range.HOURS_6;
    private DataManager data;
    private String message = "Nothing to show yet";
    private long buyLine;
    private long sellLine;
    private long offerLine;
    private boolean offerIsBuy;
    private int offerTotal;
    private int offerFilled;
    private boolean compact;
    private JPanel legendPanel;
    private List<GraphMath.OwnFill> ownFills = new ArrayList<>();

    /** The zoomed or panned time window; when {@code viewCustom} is false the window is the selected range ending now. */
    private boolean viewCustom;
    private long viewStart;
    private long viewEnd;
    /** True when the window's right edge is at "now": such a window follows new data, an unpinned one stays put. */
    private boolean viewPinned;
    /** Where the plot (price plot and volume strip) was last drawn, for the mouse handlers. */
    private Rectangle lastPlot = new Rectangle();

    public SidePanelGraph() {
        this(false);
    }

    /** @param large true for a Live graphs card: no title and range buttons, a legend row, a flexible plot */
    public SidePanelGraph(boolean large) {
        this.large = large;
        this.metrics = new Metrics(large, scale);
        applyPlotSizes();
        setLayout(new BorderLayout());
        setBackground(ColorScheme.DARKER_GRAY_COLOR);
        setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));

        title.setForeground(Color.WHITE);
        title.setFont(UiScale.font(true, 16, scale));
        JPanel ranges = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        ranges.setOpaque(false);
        for (Range r : Range.values()) {
            JLabel button = new JLabel(r.label);
            button.setFont(UiScale.font(false, 15, scale));
            button.setOpaque(true);
            button.setBorder(BorderFactory.createEmptyBorder(1, 3, 1, 3));
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            button.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    setRange(r);
                }
            });
            rangeLabels[r.ordinal()] = button;
            ranges.add(button);
        }
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(0, 2, 2, 2));
        header.add(title, BorderLayout.CENTER);
        header.add(ranges, BorderLayout.EAST);

        if (!large) {
            add(header, BorderLayout.NORTH);
        }
        add(plot, BorderLayout.CENTER);
        if (large) {
            // a compact one-row legend; the side panel has none (its tags and colours explain themselves)
            JPanel keys = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 1));
            keys.setOpaque(false);
            keys.add(legendLabel("— High", PanelStyle.ORANGE));
            keys.add(legendLabel("— Low", PanelStyle.BLUE));
            keys.add(legendLabel("▮ Buy vol", VOLUME_BUY));
            keys.add(legendLabel("▮ Sell vol", VOLUME_SELL));
            keys.add(legendLabel("▲ Your buys", PanelStyle.GREEN));
            keys.add(legendLabel("▼ Your sells", PanelStyle.RED));
            JLabel hint = legendLabel(HINT, PanelStyle.MUTED);
            hint.setHorizontalAlignment(JLabel.RIGHT);
            legendHint = hint;
            // the hint is left out when the card is too narrow for the keys and the hint on one row
            JPanel legend = new JPanel(new BorderLayout(8, 0)) {
                @Override
                public void doLayout() {
                    hint.setVisible(getWidth() >= keys.getPreferredSize().width + hint.getPreferredSize().width + 24);
                    super.doLayout();
                }
            };
            legend.setOpaque(false);
            legend.setBorder(BorderFactory.createEmptyBorder(2, 2, 0, 2));
            legend.add(keys, BorderLayout.WEST);
            legend.add(hint, BorderLayout.CENTER);
            legendPanel = legend;
            add(legend, BorderLayout.SOUTH);
        }
        refreshRangeButtons();
    }

    /** Shows a short text in place of the graph ("Loading price data...", "No Wiki price data..."). */
    public void showMessage(String itemName, String text) {
        title.setText(itemName == null ? " " : itemName);
        data = null;
        message = text;
        buyLine = 0;
        sellLine = 0;
        offerLine = 0;
        plot.repaint();
    }

    /** Shows the graph for an item. A price line of 0 or less is not drawn. */
    public void showGraph(String itemName, DataManager dataManager, long buyPrice, long sellPrice) {
        title.setText(itemName == null ? " " : itemName);
        if (data != null && dataManager != null && data.data.itemId != dataManager.data.itemId) {
            resetView();
        }
        data = dataManager;
        buyLine = buyPrice;
        sellLine = sellPrice;
        plot.repaint();
    }

    /**
     * Gives the graph the player's own trades: the suggestion log lines of the account (see
     * SuggestionLogger.readLogLines, which reads a file, so call it off the Swing thread). The "fill" lines are
     * drawn as buy and sell markers for the shown item. Swing thread only.
     */
    public void setOwnTradeLogLines(List<String> logLines) {
        ownFills = GraphMath.parseFills(logLines);
        plot.repaint();
    }

    /** The player's own trades, already parsed (see {@link GraphMath#parseFills}); the graph shows the shown item's. */
    public void setOwnFills(List<GraphMath.OwnFill> fills) {
        ownFills = fills == null ? new ArrayList<>() : new ArrayList<>(fills);
        plot.repaint();
    }

    /** Redraws after the shown data changed in place (a new /latest point was appended). */
    public void refresh() {
        plot.repaint();
    }

    /** Moves the suggestion lines without reloading the data. */
    public void setLines(long buyPrice, long sellPrice) {
        buyLine = buyPrice;
        sellLine = sellPrice;
        plot.repaint();
    }

    /**
     * Draws the player's own offer price as a solid line with a "BUY 110" / "SELL 116" tag, used while a GE slot is
     * pinned. A price of null or 0 or less clears it.
     */
    public void setOfferLine(Long price, boolean buy) {
        setOfferLine(price, buy, 0, 0);
    }

    /**
     * The same with the offer's quantity and how much of it has traded, for the label at the left end of the line
     * ("Your buy 2,670 × 1,385", or "Your buy 2,670 · 1,054/1,385" once part of it filled). A total of 0 or less
     * leaves the quantity out.
     */
    public void setOfferLine(Long price, boolean buy, int total, int filled) {
        offerLine = price == null ? 0 : Math.max(0, price);
        offerIsBuy = buy;
        offerTotal = Math.max(0, total);
        offerFilled = Math.max(0, filled);
        plot.repaint();
    }

    /**
     * Compact form for skimming many items: the header strip, the price lines and the offer lines only, with no
     * readout, volume strip or legend. A card is half as tall then.
     */
    public void setCompact(boolean value) {
        compact = value;
        if (legendPanel != null) {
            legendPanel.setVisible(!value);
        }
        revalidate();
        plot.repaint();
    }

    public void setRange(Range newRange) {
        range = newRange;
        resetView();
        refreshRangeButtons();
        plot.repaint();
    }

    /** Back to the selected range, ending now (and following new data). */
    public void resetView() {
        viewCustom = false;
        viewPinned = false;
        plot.repaint();
    }

    /** The visible time window at {@code now}: the zoomed or panned one (following now when pinned), or the range. */
    private long[] currentWindow(int now) {
        if (!viewCustom) {
            return new long[]{now - range.seconds, now};
        }
        return GraphMath.followWindow(viewPinned, viewStart, viewEnd, now);
    }

    private void applyView(long[] window, int now) {
        viewCustom = true;
        viewStart = window[0];
        viewEnd = window[1];
        viewPinned = GraphMath.isPinned(window[1], now);
        plot.repaint();
    }

    /** The first time of the fetched series: the left limit of zooming out and panning. */
    private int dataStart(int now) {
        int start = Integer.MAX_VALUE;
        if (data != null) {
            for (List<Datapoint> series : List.of(data.highDatapoints, data.lowDatapoints)) {
                for (Datapoint p : series) {
                    start = Math.min(start, p.time);
                }
            }
        }
        return start == Integer.MAX_VALUE ? now - range.seconds : start;
    }

    private void zoomAt(int x, double factor) {
        int now = (int) Instant.now().getEpochSecond();
        long[] w = currentWindow(now);
        long anchor = GraphMath.timeAt(x, w[0], w[1], lastPlot.width);
        applyView(GraphMath.zoomWindow(w[0], w[1], anchor, factor, GraphMath.MIN_VIEW_SPAN, dataStart(now), now), now);
    }

    public Range getRange() {
        return range;
    }

    private void refreshRangeButtons() {
        for (Range r : Range.values()) {
            JLabel button = rangeLabels[r.ordinal()];
            boolean on = r == range;
            button.setForeground(on ? Color.WHITE : PanelStyle.MUTED);
            button.setBackground(on ? PanelStyle.BUTTON_BACKGROUND : ColorScheme.DARKER_GRAY_COLOR);
        }
    }

    private static boolean usesFiveMinuteVolume(int visibleSeconds) {
        return visibleSeconds <= Range.HOURS_6.seconds;
    }

    private JLabel legendLabel(String text, Color color) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(UiScale.font(false, LEGEND_PX, scale));
        legendLabels.add(label);
        return label;
    }

    /** What the mouse does on a chart (the card shows it in its legend row). */
    public static final String HINT = "Shift+scroll: zoom time · drag: pan · double-click: reset · Ctrl+scroll: zoom window";

    /** Sets the UI scale of the whole chart (fonts, strokes, distances); the window's Ctrl+wheel zoom calls it. */
    public void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        metrics = new Metrics(large, scale);
        title.setFont(UiScale.font(true, 16, scale));
        for (JLabel button : rangeLabels) {
            button.setFont(UiScale.font(false, 15, scale));
        }
        for (JLabel label : legendLabels) {
            label.setFont(UiScale.font(false, LEGEND_PX, scale));
        }
        applyPlotSizes();
        revalidate();
        repaint();
    }

    private void applyPlotSizes() {
        int plotHeight = large ? CARD_PLOT_HEIGHT : PLOT_HEIGHT;
        plot.setPreferredSize(new Dimension(MainPanel.CONTENT_WIDTH,
                chromeHeight(large, large ? 1 : 2, scale) + UiScale.px(plotHeight, scale)));
        if (large) {
            plot.setMinimumSize(new Dimension(200, UiScale.px(80, scale)));
        }
    }

    /** The drawing area. */
    private final class Plot extends JPanel {

        private int hoverX = -1;
        private int hoverY = -1;
        private boolean dragging;
        private int dragX;
        private long[] dragWindow;

        Plot() {
            setOpaque(true);
            setBackground(ColorScheme.DARKER_GRAY_COLOR);
            addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    hoverX = e.getX();
                    hoverY = e.getY();
                    repaint();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    hoverX = e.getX();
                    hoverY = e.getY();
                    if (dragging && lastPlot.width > 1) {
                        int now = (int) Instant.now().getEpochSecond();
                        long span = dragWindow[1] - dragWindow[0];
                        long delta = -Math.round((e.getX() - dragX) * span / (double) (lastPlot.width - 1));
                        applyView(GraphMath.panWindow(dragWindow[0], dragWindow[1], delta, dataStart(now), now), now);
                    }
                    repaint();
                }
            });
            // Shift+wheel zooms the time axis around the mouse, in the side panel and in the cards alike. A plain wheel
            // and Ctrl+wheel (the Live graphs window's zoom) are passed on to the scroll pane, never consumed here.
            addMouseWheelListener(e -> {
                boolean overPlot = data != null && lastPlot.contains(e.getPoint());
                if (!e.isShiftDown() || !overPlot) {
                    Container parent = getParent();
                    if (parent != null) {
                        parent.dispatchEvent(SwingUtilities.convertMouseEvent(this, e, parent));
                    }
                    return;
                }
                zoomAt(e.getX(), Math.pow(1.25, e.getPreciseWheelRotation()));
                e.consume();
            });
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && data != null && lastPlot.contains(e.getPoint())) {
                        dragging = true;
                        dragX = e.getX();
                        dragWindow = currentWindow((int) Instant.now().getEpochSecond());
                        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    dragging = false;
                    setCursor(Cursor.getDefaultCursor());
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2 && lastPlot.contains(e.getPoint())) {
                        resetView();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hoverX = -1;
                    hoverY = -1;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                // the OSRS font is a pixel font: with text antialiasing off its glyphs stay sharp (checked in a render
                // against antialiasing on, which blurred them); the lines and shapes stay antialiased
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                if (data == null) {
                    g2.setFont(metrics().axis);
                    g2.setColor(PanelStyle.MUTED);
                    FontMetrics fm = g2.getFontMetrics();
                    g2.drawString(message, Math.max(0, (getWidth() - fm.stringWidth(message)) / 2), getHeight() / 2);
                    return;
                }
                draw(g2, data, range, (int) Instant.now().getEpochSecond(), getWidth(), getHeight(), hoverX, hoverY);
            } finally {
                g2.dispose();
            }
        }
    }

    private Metrics metrics() {
        return metrics;
    }

    /** Height of the volume strip in a plot of this height: about 27%, never under {@link #VOLUME_HEIGHT}. */
    static int volumeHeightFor(int plotHeight) {
        return volumeHeightFor(plotHeight, STRIP_GAP, VOLUME_HEIGHT, SIDE_VOLUME_PERCENT);
    }

    static int volumeHeightFor(int plotHeight, int gap, int minVolume, int percent) {
        return Math.max(minVolume, (plotHeight - gap) * percent / 100);
    }

    /** Height of the price plot in a plot of this height (222 px in the 310 px plot of the side panel). */
    static int priceHeightFor(int plotHeight) {
        return Math.max(1, plotHeight - STRIP_GAP - volumeHeightFor(plotHeight));
    }

    /** One price tag on the right axis (and, for most, a line across the plot). */
    private static final class Tag {
        final long price;
        final String prefix;
        final Color line;
        final Color fill;
        final Stroke stroke;
        final boolean drawLine;
        String text = "";
        int y;

        Tag(long price, String prefix, Color line, Color fill, Stroke stroke, boolean drawLine) {
            this.price = price;
            this.prefix = prefix;
            this.line = line;
            this.fill = fill;
            this.stroke = stroke;
            this.drawLine = drawLine;
        }
    }

    private static Datapoint last(List<Datapoint> series) {
        return series.isEmpty() ? null : series.get(series.size() - 1);
    }

    /**
     * Draws the whole chart into a w by h area: header strip, readout, price plot with its price axis and tags,
     * volume strip, time axis, and the crosshair when the mouse (hoverX, hoverY) is over the plot. Package-private
     * so a test can render it.
     */
    void draw(Graphics2D g2, DataManager dm, Range r, int now, int w, int h, int hoverX, int hoverY) {
        final Metrics f = metrics();
        final FontMetrics axisFm = g2.getFontMetrics(f.axis);
        final FontMetrics tagFm = g2.getFontMetrics(f.tag);
        final ZoneId zone = ZoneId.systemDefault();
        final long[] window = currentWindow(now);
        final int xMin = (int) window[0];
        final int xMax = (int) window[1];
        // label and volume resolution follow the visible span (never less than the range, so a 7d chart keeps day names)
        final int visibleSeconds = xMax - xMin;
        final int spanSeconds = Math.max(r.seconds, visibleSeconds);

        List<GraphMath.OwnFill> fills = GraphMath.visibleFills(ownFills, dm.data.itemId, xMin, xMax);

        long lo = Long.MAX_VALUE;
        long hi = Long.MIN_VALUE;
        for (List<Datapoint> series : List.of(dm.highDatapoints, dm.lowDatapoints)) {
            for (Datapoint p : series) {
                if (p.time >= xMin && p.time <= xMax) {
                    lo = Math.min(lo, p.price);
                    hi = Math.max(hi, p.price);
                }
            }
        }
        if (hi == Long.MIN_VALUE) {
            g2.setFont(f.axis);
            g2.setColor(PanelStyle.MUTED);
            String text = (viewCustom ? "No prices in this window" : "No prices in the last " + r.label);
            g2.drawString(text, Math.max(0, (w - axisFm.stringWidth(text)) / 2), h / 2);
            return;
        }
        final long rangeHigh = hi;
        final long rangeLow = lo;
        long[] extra = new long[fills.size() + 3];
        extra[0] = buyLine;
        extra[1] = sellLine;
        extra[2] = offerLine;
        for (int i = 0; i < fills.size(); i++) {
            extra[i + 3] = fills.get(i).avgPrice;
        }
        for (long v : extra) {
            if (v > 0) {
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
        }
        long pad = Math.max(1L, (hi - lo) / 10);
        if (hi == lo) {
            pad = Math.max(1L, hi / 100);
        }
        final long yMin = Math.max(0L, lo - pad);
        final long yMax = hi + pad;

        // ---- layout: header strip, readout, plot (price + volume), time axis
        String sampleTime = GraphMath.timeLabel(xMax, spanSeconds, zone);
        String sample = GraphMath.readout(sampleTime, 1_423_000L, 1_423_000L, 1_423L, 1_423L);
        final int readoutLines = compact ? 0 : axisFm.stringWidth(sample) + 6 <= w ? 1 : 2;
        final int readoutH = compact ? 0 : readoutLines * f.lineHeight + 4;
        final int plotTop = f.headerHeight + readoutH;
        final int plotH = Math.max(40, h - plotTop - f.timeHeight);
        final int volumeH = compact ? 0 : volumeHeightFor(plotH, f.stripGap, f.minVolume, f.volumePercent);
        final int priceH = compact ? plotH : Math.max(1, plotH - f.stripGap - volumeH);
        final int volTop = priceH + f.stripGap;
        lastPlot = new Rectangle(0, plotTop, w, plotH);

        // ---- price axis: gridlines, tags and the axis width (the widest label), shortening numbers if it is too wide
        long[] ticks = GraphMath.niceTicks(yMin, yMax);
        List<Tag> tags = new ArrayList<>();
        if (sellLine > 0) {
            tags.add(new Tag(sellLine, "SELL? ", PanelStyle.ORANGE, PanelStyle.ORANGE, f.dashed, true));
        }
        if (buyLine > 0) {
            tags.add(new Tag(buyLine, "BUY? ", PanelStyle.GREEN, PanelStyle.GREEN.darker(), f.dashed, true));
        }
        if (offerLine > 0) {
            Color offerColor = offerIsBuy ? OFFER_BUY : OFFER_SELL;
            tags.add(new Tag(offerLine, offerIsBuy ? "BUY " : "SELL ", offerColor, offerColor, f.offerStroke, true));
        }
        Datapoint lastHigh = last(dm.highDatapoints);
        Datapoint lastLow = last(dm.lowDatapoints);
        if (lastHigh != null && lastHigh.time >= xMin) {
            tags.add(new Tag(lastHigh.price, "", PanelStyle.ORANGE, PanelStyle.ORANGE, f.dotted, true));
        }
        if (lastLow != null && lastLow.time >= xMin) {
            tags.add(new Tag(lastLow.price, "", PanelStyle.BLUE, PanelStyle.BLUE.darker(), f.dotted, true));
        }

        int axisW = 0;
        String[] tickText = new String[0];
        for (int sig = 3; sig >= 2; sig--) {
            tickText = GraphMath.tickLabels(ticks, sig);
            int[] widths = new int[tickText.length + tags.size()];
            for (int i = 0; i < tickText.length; i++) {
                widths[i] = axisFm.stringWidth(tickText[i]);
            }
            for (int i = 0; i < tags.size(); i++) {
                Tag t = tags.get(i);
                t.text = t.prefix + GraphMath.compact(t.price, sig);
            }
            // the current high and low tags must not read the same when their prices differ (1.5M and 1.5M)
            if (lastHigh != null && lastLow != null && lastHigh.time >= xMin && lastLow.time >= xMin
                    && lastHigh.price != lastLow.price) {
                Tag hiTag = tags.get(tags.size() - 2);
                Tag loTag = tags.get(tags.size() - 1);
                for (int more = 1; more <= 2 && hiTag.text.equals(loTag.text); more++) {
                    hiTag.text = GraphMath.compact(hiTag.price, sig + more);
                    loTag.text = GraphMath.compact(loTag.price, sig + more);
                }
            }
            for (int i = 0; i < tags.size(); i++) {
                widths[tickText.length + i] = tagFm.stringWidth(tags.get(i).text);
            }
            axisW = GraphMath.axisWidth(widths, f.axisPad);
            if (w - axisW >= w * 0.5) {
                break;
            }
        }
        axisW = Math.min(axisW, w / 2);
        final int plotW = w - axisW;
        final int tagH = tagFm.getHeight() + 2;

        // tag positions on the axis, pushed apart where they would overlap
        int[] tagYs = new int[tags.size()];
        for (int i = 0; i < tagYs.length; i++) {
            tagYs[i] = Math.round(GraphMath.yFor(tags.get(i).price, yMin, yMax, priceH));
        }
        tagYs = GraphMath.spreadTags(tagYs, tagH, tagH / 2, priceH - tagH / 2);
        for (int i = 0; i < tagYs.length; i++) {
            tags.get(i).y = tagYs[i];
        }

        // ---- hover: which moment the readout and the crosshair describe
        boolean inPlot = hoverX >= 0 && hoverX < plotW && hoverY >= plotTop && hoverY < plotTop + plotH;
        long hoverTime = inPlot ? GraphMath.timeAt(hoverX, xMin, xMax, plotW) : -1;

        VolumeSeries volume = volumeSeries(dm.data, visibleSeconds);
        final int[] fillXs = new int[fills.size()];
        final int[] fillYs = new int[fills.size()];

        drawHeader(g2, f, dm, xMin, w, rangeHigh, rangeLow);
        if (!compact) {
            drawReadout(g2, f, dm, volume, spanSeconds, zone, inPlot, hoverTime, readoutLines, f.headerHeight, w);
        }

        // ---- the plot area (y = 0 is the top of the price plot)
        Graphics2D p = (Graphics2D) g2.create();
        try {
            p.translate(0, plotTop);

            // gridlines and their labels on the right axis (a label is skipped where a tag sits)
            p.setFont(f.axis);
            for (int i = 0; i < ticks.length; i++) {
                int y = Math.round(GraphMath.yFor(ticks[i], yMin, yMax, priceH));
                p.setColor(GRIDLINE);
                p.setStroke(f.thin);
                p.drawLine(0, y, plotW, y);
                boolean covered = false;
                for (Tag t : tags) {
                    covered |= Math.abs(t.y - y) < tagH;
                }
                if (!covered) {
                    p.setColor(PanelStyle.MUTED);
                    p.drawString(tickText[i], plotW + f.tickPad, y + (axisFm.getAscent() - axisFm.getDescent()) / 2);
                }
            }

            if (!compact) {
                drawVolume(p, f, volume, xMin, xMax, plotW, axisW, volTop, volumeH);
            }

            // price lines across the plot: current high and low (dotted), suggestion (dashed), own order (solid)
            for (Tag t : tags) {
                if (!t.drawLine) {
                    continue;
                }
                int y = Math.round(GraphMath.yFor(t.price, yMin, yMax, priceH));
                p.setColor(t.stroke == f.dotted ? withAlpha(t.line, 150) : t.line);
                p.setStroke(t.stroke);
                p.drawLine(0, y, plotW, y);
            }

            p.setStroke(f.lineStroke);
            drawSeries(p, dm.highDatapoints, PanelStyle.ORANGE, xMin, xMax, yMin, yMax, plotW, priceH);
            drawSeries(p, dm.lowDatapoints, PanelStyle.BLUE, xMin, xMax, yMin, yMax, plotW, priceH);

            // the player's own fills: green up-triangle for a buy, red down-triangle for a sell
            p.setStroke(f.thin);
            for (int i = 0; i < fills.size(); i++) {
                GraphMath.OwnFill fill = fills.get(i);
                int x = Math.round(GraphMath.xFor(fill.time, xMin, xMax, plotW));
                int y = Math.round(GraphMath.yFor(fill.avgPrice, yMin, yMax, priceH));
                fillXs[i] = x;
                fillYs[i] = y + plotTop;
                drawTriangle(p, x, y, fill.buy, f.fillMarker, f.thin);
            }

            // price tags on the right axis
            p.setFont(f.tag);
            p.setStroke(f.thin);
            for (Tag t : tags) {
                drawAxisTag(p, tagFm, t.text, t.fill, t.y, plotW, axisW, tagH, Color.WHITE);
            }

            // crosshair
            if (inPlot) {
                p.setColor(CROSSHAIR);
                p.setStroke(f.crosshair);
                p.drawLine(hoverX, 0, hoverX, plotH);
                int cy = hoverY - plotTop;
                if (cy >= 0 && cy <= priceH) {
                    p.drawLine(0, cy, plotW, cy);
                    long price = GraphMath.priceAt(cy, yMin, yMax, priceH);
                    p.setFont(f.tag);
                    p.setStroke(f.thin);
                    drawAxisTag(p, tagFm, GraphMath.compact(Math.max(0, price)), CROSSHAIR_TAG,
                            Math.max(tagH / 2, Math.min(priceH - tagH / 2, cy)), plotW, axisW, tagH, Color.WHITE);
                }
            }
        } finally {
            p.dispose();
        }

        if (inPlot && !compact) {
            int pick = GraphMath.nearestMarker(fillXs, fillYs, hoverX, hoverY, GraphMath.FILL_PICK_RADIUS);
            drawHoverBox(g2, f, hoverValues(dm, volume, hoverTime), GraphMath.timeLabel(hoverTime, spanSeconds, zone),
                    pick < 0 ? null : fills.get(pick), hoverX, hoverY, new Rectangle(0, plotTop, plotW, plotH));
        }

        drawTimeAxis(g2, f, spanSeconds, xMin, xMax, zone, plotW, w, plotTop + plotH, inPlot ? hoverX : -1, hoverTime);
    }

    /** The values at a hovered moment: the nearest high and low point and the volume bucket containing it. */
    private static final class HoverValues {
        Long high;
        Long low;
        Long buyVol;
        Long sellVol;
    }

    private static HoverValues hoverValues(DataManager dm, VolumeSeries v, long time) {
        HoverValues r = new HoverValues();
        Datapoint hp = GraphMath.nearest(dm.highDatapoints, time);
        Datapoint lp = GraphMath.nearest(dm.lowDatapoints, time);
        r.high = hp == null ? null : hp.price;
        r.low = lp == null ? null : lp.price;
        int bi = GraphMath.bucketIndexAt(v.times, v.bucket, time);
        if (bi >= 0) {
            r.buyVol = (long) v.highs[bi];
            r.sellVol = (long) v.lows[bi];
        }
        return r;
    }

    /** The floating box next to the cursor with the hovered moment's full values, kept inside {@code area}. */
    private static void drawHoverBox(Graphics2D g2, Metrics f, HoverValues hv, String timeText, GraphMath.OwnFill fill,
                                     int cx, int cy, Rectangle area) {
        g2.setFont(f.axis);
        FontMetrics fm = g2.getFontMetrics();
        int padX = UiScale.px(6, f.scale);
        int padY = UiScale.px(4, f.scale);
        List<String> lines = GraphMath.hoverLines(timeText, hv.high, hv.low, hv.buyVol, hv.sellVol, fill, false);
        int textW = 0;
        for (String s : lines) {
            textW = Math.max(textW, fm.stringWidth(s));
        }
        if (textW + 2 * padX > area.width) {
            lines = GraphMath.hoverLines(timeText, hv.high, hv.low, hv.buyVol, hv.sellVol, fill, true);
            textW = 0;
            for (String s : lines) {
                textW = Math.max(textW, fm.stringWidth(s));
            }
        }
        int boxW = Math.min(area.width, textW + 2 * padX);
        int lineH = Math.max(fm.getHeight(), f.lineHeight);
        int boxH = lines.size() * lineH + 2 * padY;
        int[] o = GraphMath.hoverBoxOrigin(cx, cy, boxW, boxH, area.x, area.y, area.width, area.height);
        int arc = UiScale.px(6, f.scale);
        g2.setColor(HOVER_BOX_BACKGROUND);
        g2.fillRoundRect(o[0], o[1], boxW - 1, boxH - 1, arc, arc);
        g2.setColor(CROSSHAIR);
        g2.setStroke(f.thin);
        g2.drawRoundRect(o[0], o[1], boxW - 1, boxH - 1, arc, arc);
        int baseline = o[1] + padY + (lineH - fm.getHeight()) / 2 + fm.getAscent();
        int tx = o[0] + padX;
        for (String s : lines) {
            if (s.startsWith("High ")) {
                g2.setColor(PanelStyle.ORANGE);
                g2.drawString(s, tx, baseline);
            } else if (s.startsWith("Low ")) {
                g2.setColor(PanelStyle.BLUE);
                g2.drawString(s, tx, baseline);
            } else if (s.startsWith("H ")) {
                int split = s.indexOf(" · ");
                String hi = s.substring(0, split);
                g2.setColor(PanelStyle.ORANGE);
                g2.drawString(hi, tx, baseline);
                int sepX = tx + fm.stringWidth(hi);
                g2.setColor(PanelStyle.MUTED);
                g2.drawString(" · ", sepX, baseline);
                g2.setColor(PanelStyle.BLUE);
                g2.drawString(s.substring(split + 3), sepX + fm.stringWidth(" · "), baseline);
            } else if (s.startsWith("Your buy")) {
                g2.setColor(PanelStyle.GREEN);
                g2.drawString(s, tx, baseline);
            } else if (s.startsWith("Your sell")) {
                g2.setColor(PanelStyle.RED);
                g2.drawString(s, tx, baseline);
            } else {
                g2.setColor(PanelStyle.TEXT);
                g2.drawString(s, tx, baseline);
            }
            baseline += lineH;
        }
    }

    /** The header strip: last price large, the change over the range, and the range high and low. */
    private void drawHeader(Graphics2D g2, Metrics f, DataManager dm, int xMin, int w, long rangeHigh, long rangeLow) {
        Datapoint lastHigh = last(dm.highDatapoints);
        Datapoint lastLow = last(dm.lowDatapoints);
        Datapoint latest = lastHigh != null ? lastHigh : lastLow;
        FontMetrics priceFm = g2.getFontMetrics(f.price);
        int baseline = (f.headerHeight - priceFm.getHeight()) / 2 + priceFm.getAscent();
        int x = 2;
        if (latest != null) {
            String priceText = String.format(Locale.US, "%,d", latest.price);
            g2.setFont(f.price);
            g2.setColor(Color.WHITE);
            g2.drawString(priceText, x, baseline);
            x += priceFm.stringWidth(priceText) + 8;
        }
        Double change = LiveGraphData.changeFraction(dm.highDatapoints, dm.lowDatapoints, xMin);
        if (change != null) {
            String changeText = GraphMath.formatChange(change);
            g2.setFont(f.change);
            g2.setColor(change > 0.00005 ? PanelStyle.GREEN : change < -0.00005 ? PanelStyle.RED : PanelStyle.MUTED);
            g2.drawString(changeText, x, baseline);
            x += g2.getFontMetrics().stringWidth(changeText) + 10;
        }
        FontMetrics axisFm = g2.getFontMetrics(f.axis);
        g2.setFont(f.axis);
        g2.setColor(PanelStyle.MUTED);
        for (int sig = 4; sig >= 2; sig--) {
            String hl = "H " + GraphMath.compact(rangeHigh, sig) + " · L " + GraphMath.compact(rangeLow, sig);
            int hlW = axisFm.stringWidth(hl);
            if (w - 2 - hlW >= x) {
                g2.drawString(hl, w - 2 - hlW, baseline);
                break;
            }
        }
    }

    /** The one-line readout above the plot: the hovered moment, or the latest bucket when the mouse is elsewhere. */
    private void drawReadout(Graphics2D g2, Metrics f, DataManager dm, VolumeSeries v, int spanSeconds, ZoneId zone,
                             boolean hovering, long hoverTime, int lines, int top, int w) {
        Long high;
        Long low;
        Long buyVol = null;
        Long sellVol = null;
        long time;
        if (hovering) {
            time = hoverTime;
            HoverValues hv = hoverValues(dm, v, time);
            high = hv.high;
            low = hv.low;
            buyVol = hv.buyVol;
            sellVol = hv.sellVol;
        } else {
            Datapoint hp = last(dm.highDatapoints);
            Datapoint lp = last(dm.lowDatapoints);
            high = hp == null ? null : hp.price;
            low = lp == null ? null : lp.price;
            time = Math.max(hp == null ? 0 : hp.time, lp == null ? 0 : lp.time);
            int n = v.times.length;
            if (n > 0) {
                buyVol = (long) v.highs[n - 1];
                sellVol = (long) v.lows[n - 1];
            }
        }
        String timeText = GraphMath.timeLabel(time, spanSeconds, zone);
        g2.setFont(f.axis);
        g2.setColor(PanelStyle.TEXT);
        FontMetrics fm = g2.getFontMetrics();
        int baseline = top + 2 + (f.lineHeight - fm.getHeight()) / 2 + fm.getAscent();
        if (lines == 1) {
            g2.drawString(GraphMath.readout(timeText, high, low, buyVol, sellVol), 2, baseline);
        } else {
            g2.drawString(GraphMath.readoutPrices(timeText, high, low), 2, baseline);
            g2.drawString(GraphMath.readoutVolume(buyVol, sellVol), 2, baseline + f.lineHeight);
        }
    }

    /** The time axis along the bottom (3 to 5 labels that fit) and, on hover, the time tag of the crosshair. */
    private void drawTimeAxis(Graphics2D g2, Metrics f, int spanSeconds, int xMin, int xMax, ZoneId zone, int plotW, int w,
                              int top, int hoverX, long hoverTime) {
        g2.setFont(f.axis);
        FontMetrics fm = g2.getFontMetrics();
        int baseline = top + (f.timeHeight - fm.getHeight()) / 2 + fm.getAscent();
        int offset = zone.getRules().getOffset(Instant.ofEpochSecond(xMax)).getTotalSeconds();
        for (int maxCount = 5; maxCount >= 2; maxCount--) {
            long[] ticks = GraphMath.timeTicks(xMin, xMax, maxCount, offset);
            int[] lefts = new int[ticks.length];
            int[] widths = new int[ticks.length];
            String[] labels = new String[ticks.length];
            boolean fits = true;
            int prevRight = -1000;
            for (int i = 0; i < ticks.length; i++) {
                labels[i] = GraphMath.timeLabel(ticks[i], spanSeconds, zone);
                widths[i] = fm.stringWidth(labels[i]);
                int cx = Math.round(GraphMath.xFor(ticks[i], xMin, xMax, plotW));
                lefts[i] = Math.max(0, Math.min(w - widths[i], cx - widths[i] / 2));
                if (lefts[i] < prevRight + 8) {
                    fits = false;
                }
                prevRight = lefts[i] + widths[i];
            }
            if (fits || maxCount == 2) {
                g2.setColor(PanelStyle.MUTED);
                int tagWidth = hoverX >= 0
                        ? g2.getFontMetrics(f.tag).stringWidth(GraphMath.timeLabel(hoverTime, spanSeconds, zone)) + 12 : 0;
                int tagLeft = Math.max(0, Math.min(w - tagWidth, hoverX - tagWidth / 2));
                for (int i = 0; i < ticks.length; i++) {
                    // a label the crosshair's time tag would sit on is left out
                    boolean hidden = hoverX >= 0 && lefts[i] < tagLeft + tagWidth + 4 && lefts[i] + widths[i] > tagLeft - 4;
                    if (!hidden) {
                        g2.drawString(labels[i], lefts[i], baseline);
                    }
                }
                break;
            }
        }
        if (hoverX >= 0) {
            g2.setFont(f.tag);
            FontMetrics tfm = g2.getFontMetrics();
            String text = GraphMath.timeLabel(hoverTime, spanSeconds, zone);
            int tw = tfm.stringWidth(text) + 12;
            int tx = Math.max(0, Math.min(w - tw, hoverX - tw / 2));
            g2.setColor(CROSSHAIR_TAG);
            g2.fillRoundRect(tx, top + 1, tw, f.timeHeight - 2, 6, 6);
            g2.setColor(Color.WHITE);
            g2.drawString(text, tx + 6, baseline);
        }
    }

    /** A filled rounded tag on the right axis, centred on y, with its text in white bold. */
    private static void drawAxisTag(Graphics2D g2, FontMetrics fm, String text, Color fill, int y, int plotW,
                                    int axisW, int tagH, Color textColor) {
        int x = plotW + 1;
        int width = axisW - 1;
        g2.setColor(fill);
        g2.fillRoundRect(x, y - tagH / 2, width, tagH, 6, 6);
        g2.setColor(textColor);
        g2.drawString(text, x + Math.max(2, (width - fm.stringWidth(text)) / 2),
                y + (fm.getAscent() - fm.getDescent()) / 2);
    }

    private static void drawTriangle(Graphics2D g2, int x, int y, boolean up, int height, Stroke outline) {
        int half = height / 2;
        int[] xs = {x - half, x + half, x};
        int[] ys = up ? new int[]{y + half, y + half, y - half} : new int[]{y - half, y - half, y + half};
        g2.setColor(up ? PanelStyle.GREEN : PanelStyle.RED);
        g2.fillPolygon(xs, ys, 3);
        g2.setColor(new Color(0x101010));
        g2.setStroke(outline);
        g2.drawPolygon(xs, ys, 3);
    }

    private static void drawSeries(Graphics2D g2, List<Datapoint> series, Color color, int xMin, int xMax,
                                   long yMin, long yMax, int w, int priceH) {
        Path2D.Float path = new Path2D.Float();
        boolean started = false;
        for (Datapoint p : series) {
            if (p.time < xMin || p.time > xMax) {
                continue;
            }
            float x = GraphMath.xFor(p.time, xMin, xMax, w);
            float y = GraphMath.yFor(p.price, yMin, yMax, priceH);
            if (started) {
                path.lineTo(x, y);
            } else {
                path.moveTo(x, y);
                started = true;
            }
        }
        if (started) {
            g2.setColor(color);
            g2.draw(path);
        }
    }

    /** The volume buckets of a range: 5 minute buckets up to 6h (when there are any), else 1 hour buckets. */
    private static final class VolumeSeries {
        int[] times = new int[0];
        int[] highs = new int[0];
        int[] lows = new int[0];
        int bucket = 3600;
    }

    private static VolumeSeries volumeSeries(Data d, int visibleSeconds) {
        VolumeSeries v = new VolumeSeries();
        boolean fiveMinute = usesFiveMinuteVolume(visibleSeconds) && d.volume5mTimes != null && d.volume5mTimes.length > 0
                && d.volume5mHighs != null && d.volume5mLows != null;
        int[] times = fiveMinute ? d.volume5mTimes : d.volume1hTimes;
        int[] highs = fiveMinute ? d.volume5mHighs : d.volume1hHighs;
        int[] lows = fiveMinute ? d.volume5mLows : d.volume1hLows;
        if (times != null && highs != null && lows != null) {
            int n = Math.min(times.length, Math.min(highs.length, lows.length));
            v.times = Arrays.copyOf(times, n);
            v.highs = Arrays.copyOf(highs, n);
            v.lows = Arrays.copyOf(lows, n);
        }
        v.bucket = fiveMinute ? 300 : 3600;
        return v;
    }

    /**
     * Per bucket one teal bar (insta-buy volume) and one red bar (insta-sell volume), side by side, at 70% opacity.
     * The biggest bucket's size is the "Vol" label in the top-right corner of the strip.
     */
    private static void drawVolume(Graphics2D g2, Metrics f, VolumeSeries v, int xMin, int xMax, int plotW, int axisW,
                                   int top, int stripH) {
        g2.setColor(new Color(0, 0, 0, 40));
        g2.fillRect(0, top, plotW, stripH);
        g2.setColor(PanelStyle.GRID);
        g2.drawLine(0, top - 1, plotW, top - 1);
        long max = GraphMath.maxVolume(v.times, v.highs, v.lows, v.bucket, xMin, xMax);
        float bucketPx = v.bucket * (float) (plotW - 1) / (xMax - xMin);
        int half = Math.max(1, (int) ((bucketPx - 1) / 2));
        int bottom = top + stripH;
        Color buy = withAlpha(VOLUME_BUY, 178);
        Color sell = withAlpha(VOLUME_SELL, 178);
        for (int i = 0; i < v.times.length; i++) {
            if (v.times[i] + v.bucket < xMin || v.times[i] > xMax) {
                continue;
            }
            int x = Math.round(GraphMath.xFor(Math.max(v.times[i], xMin), xMin, xMax, plotW));
            int hh = GraphMath.barHeight(v.highs[i], max, stripH);
            int lh = GraphMath.barHeight(v.lows[i], max, stripH);
            g2.setColor(buy);
            g2.fillRect(x, bottom - hh, half, hh);
            g2.setColor(sell);
            g2.fillRect(x + half, bottom - lh, half, lh);
        }
        g2.setFont(f.axis);
        FontMetrics fm = g2.getFontMetrics();
        String label = "Vol " + GraphMath.compact(max);
        int lw = fm.stringWidth(label);
        g2.setColor(PanelStyle.MUTED);
        int baseline = top + fm.getAscent() + 1;
        if (lw + 4 <= axisW) {
            g2.drawString(label, plotW + Math.max(4, (axisW - lw) / 2), baseline);
        } else {
            // not enough room on the axis: the label goes inside the strip, on a dark backing
            g2.setColor(new Color(20, 20, 20, 200));
            g2.fillRect(plotW - lw - 6, top, lw + 6, fm.getHeight() + 2);
            g2.setColor(PanelStyle.MUTED);
            g2.drawString(label, plotW - lw - 3, baseline);
        }
    }

    private static Color withAlpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
    }
}
