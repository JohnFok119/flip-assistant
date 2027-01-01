package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.UiScale;

import javax.swing.JComponent;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

/**
 * The one chart of every Live graphs view. SPARK is a bare trend line, TILE adds the volume bars and a 3 label price
 * axis, BIG adds a 6 label axis, time labels and a hover crosshair. Line mode draws the averaged instant-buy
 * and instant-sell lines with a faint gold fill between them (hovering shows the exact prices); candle mode draws
 * green and red candles from the mid line.
 *
 * <p>Swing thread only. The owner feeds it the Wiki points; it fetches nothing.
 */
public class LiveChart extends JComponent {

    public enum Mode { SPARK, TILE, BIG }

    public enum Style { LINE, CANDLES }

    private static final Color BG = LiveGraphsTheme.BG;
    private static final Color FG = LiveGraphsTheme.FG;
    private static final Color MUTED = LiveGraphsTheme.MUTED;
    private static final Color UP = LiveGraphsTheme.UP;
    private static final Color DOWN = LiveGraphsTheme.DOWN;
    private static final Color HI_LINE = LiveGraphsTheme.HI_LINE;
    private static final Color LO_LINE = LiveGraphsTheme.LO_LINE;
    private static final Color YOURS = LiveGraphsTheme.YOURS;
    private static final Color SUGGESTED = LiveGraphsTheme.SUGGESTED;
    private static final Color GRID = LiveGraphsTheme.GRID;
    private static final Color VOL_BUY = new Color(LiveGraphsTheme.VOLUME_BUY.getRed(), LiveGraphsTheme.VOLUME_BUY.getGreen(),
            LiveGraphsTheme.VOLUME_BUY.getBlue(), 178);
    private static final Color VOL_SELL = new Color(LiveGraphsTheme.VOLUME_SELL.getRed(), LiveGraphsTheme.VOLUME_SELL.getGreen(),
            LiveGraphsTheme.VOLUME_SELL.getBlue(), 178);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.US).withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM-dd", Locale.US).withZone(ZoneOffset.UTC);

    private final Mode mode;
    private double scale = UiScale.DEFAULT;
    private Style style = Style.LINE;
    private Range range = Range.HOURS_6;
    private boolean showVolume = true;
    private List<Candles.Point> points = new ArrayList<>();
    private List<Candles.Point> visible = new ArrayList<>();
    private List<Candles.Candle> candles = new ArrayList<>();

    private boolean loading;
    private int builtSize = -1;
    private long builtNewest;
    private String offerText;
    private long offerPrice;
    private boolean offerSuggested;
    private int hoverX = -1;
    private Candles.Point hovered;
    private Consumer<Candles.Point> hoverListener = p -> { };

    public LiveChart(Mode mode) {
        this.mode = mode;
        setOpaque(true);
        setPreferredSize(new Dimension(mode == Mode.SPARK ? 90 : 300, mode == Mode.SPARK ? 24 : mode == Mode.TILE ? 130 : 320));
        if (hasHover(mode)) {
            MouseAdapter hover = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    hoverX = e.getX();
                    updateHover();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hoverX = -1;
                    hovered = null;
                    hoverListener.accept(null);
                    repaint();
                }
            };
            addMouseMotionListener(hover);
            addMouseListener(hover);
        }
    }

    /** The window zoom: the axis and readout text and the fixed paddings multiply by it. */
    void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        repaint();
    }

    private int px(int base) {
        return UiScale.px(base, scale);
    }

    /** The chart's small text; the small OSRS font at 100%. */
    private java.awt.Font textFont() {
        return UiScale.font(false, LiveGraphsTheme.SMALL_PX, scale);
    }

    /** True when charts of this mode follow the mouse with a crosshair and a readout: every mode but the bare SPARK. */
    static boolean hasHover(Mode mode) {
        return mode != Mode.SPARK;
    }

    /** Line or candles; the candles are built whatever the style, so switching only repaints. */
    public void setStyle(Style style) {
        if (this.style != style) {
            this.style = style;
            repaint();
        }
    }

    public void setRange(Range range) {
        if (this.range != range) {
            this.range = range;
            rebuild();
        }
    }

    /** Shows "Loading..." instead of "No price data" while the series of the item is on its way. */
    public void setLoading(boolean loading) {
        if (this.loading != loading) {
            this.loading = loading;
            repaint();
        }
    }

    public void setShowVolume(boolean showVolume) {
        this.showVolume = showVolume;
        repaint();
    }

    /** Points sorted by time; the chart shows the last range of them. */
    public void setPoints(List<Candles.Point> points) {
        List<Candles.Point> next = points == null ? new ArrayList<>() : points;
        boolean same = next == this.points && next.size() == builtSize
                && (next.isEmpty() || next.get(next.size() - 1).time == builtNewest);
        this.points = next;
        if (!same) {
            rebuild();
        }
    }

    /** Told the point under the crosshair (null when the mouse leaves). TILE and BIG. */
    public void setHoverListener(Consumer<Candles.Point> listener) {
        this.hoverListener = listener == null ? p -> { } : listener;
    }

    /** The player's offer as a dashed line, e.g. side "BUY", remaining 3,106 at price 144; null side clears it. */
    public void setOffer(String side, long remaining, long price) {
        if (side == null || price <= 0) {
            offerText = null;
        } else {
            offerText = ChartMath.offerLabel(side, remaining, price);
            offerPrice = price;
            offerSuggested = false;
        }
        repaint();
    }

    /** The suggested price as a dashed line with a SUGGESTED label. */
    public void setSuggested(long price) {
        if (price <= 0) {
            offerText = null;
        } else {
            offerText = ChartMath.suggestedLabel(price);
            offerPrice = price;
            offerSuggested = true;
        }
        repaint();
    }

    private void rebuild() {
        CandleCache.Built built = CandleCache.SHARED.get(points, range);
        visible = built.visible;
        candles = built.candles;
        builtSize = points.size();
        builtNewest = points.isEmpty() ? 0 : points.get(points.size() - 1).time;
        updateHover();
        repaint();
    }

    private void updateHover() {
        hovered = null;
        if (hasHover(mode) && hoverX >= 0 && !visible.isEmpty()) {
            int[] xs = new int[visible.size()];
            Plot pl = plot();
            long from = visible.get(0).time;
            long to = visible.get(visible.size() - 1).time;
            for (int i = 0; i < xs.length; i++) {
                xs[i] = ChartMath.xFor(visible.get(i).time, from, to, pl.left, pl.width);
            }
            int idx = ChartMath.nearestIndex(xs, hoverX);
            hovered = idx < 0 ? null : visible.get(idx);
        }
        hoverListener.accept(hovered);
        repaint();
    }

    private static final class Plot {
        int left, top, width, height, volTop, volHeight, axisWidth;
    }

    private Plot plot() {
        Plot p = new Plot();
        int w = getWidth();
        int h = getHeight();
        boolean axis = mode != Mode.SPARK;
        p.axisWidth = axis ? px(mode == Mode.BIG ? 52 : 44) : 0;
        p.left = mode == Mode.SPARK ? 1 : px(4);
        p.top = mode == Mode.SPARK ? 1 : px(6);
        p.width = Math.max(10, w - p.left - p.axisWidth - px(2));
        int bottom = h - px(mode == Mode.BIG ? 16 : 4);
        boolean vol = showVolume && mode != Mode.SPARK;
        p.volHeight = vol ? Math.max(px(12), (bottom - p.top) / 5) : 0;
        p.height = Math.max(10, bottom - p.top - p.volHeight - (vol ? px(4) : 0));
        p.volTop = p.top + p.height + px(4);
        return p;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(BG);
            g2.fillRect(0, 0, getWidth(), getHeight());
            boolean candleMode = style == Style.CANDLES && mode != Mode.SPARK;
            Plot pl = plot();
            int step = ChartMath.lineStep(range, pl.width, mode == Mode.SPARK ? 3 : px(10));
            List<double[]> highs = ChartMath.line(visible, true, step);
            List<double[]> lows = ChartMath.line(visible, false, step);
            double[] b = ChartMath.bounds(candleMode ? candles : null, highs, lows, offerText == null ? 0 : offerPrice);
            if (b == null || visible.isEmpty()) {
                g2.setFont(textFont());
                g2.setColor(MUTED);
                g2.drawString(loading ? "Loading..." : "No price data", px(6), getHeight() / 2);
                return;
            }
            long from = visible.get(0).time;
            long to = visible.get(visible.size() - 1).time;
            if (mode != Mode.SPARK) {
                drawGrid(g2, pl, b);
            }
            if (candleMode) {
                drawCandles(g2, pl, b, from, to);
            } else {
                drawLines(g2, pl, b, from, to, highs, lows);
            }
            if (showVolume && mode != Mode.SPARK) {
                drawVolume(g2, pl, from, to, candleMode);
            }
            if (mode != Mode.SPARK) {
                drawOffer(g2, pl, b);
                drawLastTag(g2, pl, b);
            }
            if (mode == Mode.BIG) {
                drawTimeLabels(g2, pl, from, to);
            }
            if (hasHover(mode)) {
                drawCrosshair(g2, pl, b, from, to);
            }
        } finally {
            g2.dispose();
        }
    }

    private void drawGrid(Graphics2D g2, Plot pl, double[] b) {
        g2.setFont(textFont());
        FontMetrics fm = g2.getFontMetrics();
        for (long v : Candles.axisValues(b[0], b[1], mode == Mode.BIG ? 6 : 3)) {
            int y = ChartMath.yFor(v, b[0], b[1], pl.top, pl.height);
            g2.setColor(GRID);
            g2.drawLine(pl.left, y, pl.left + pl.width, y);
            g2.setColor(MUTED);
            g2.drawString(shortGp(v), pl.left + pl.width + px(4), y + fm.getAscent() / 2 - 1);
        }
    }

    private void drawLines(Graphics2D g2, Plot pl, double[] b, long from, long to,
                           List<double[]> highs, List<double[]> lows) {
        // exact sub-pixel positions, so a gentle slope does not turn into a staircase
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        if (mode != Mode.SPARK && !highs.isEmpty() && !lows.isEmpty()) {
            List<double[]> back = new ArrayList<>(lows);
            Collections.reverse(back);
            Path2D area = path(highs, pl, b, from, to);
            area.append(path(back, pl, b, from, to), true);
            area.closePath();
            // shade only the times both sides have a price for
            double left = Math.max(highs.get(0)[0], lows.get(0)[0]);
            double right = Math.min(highs.get(highs.size() - 1)[0], lows.get(lows.size() - 1)[0]);
            int x = ChartMath.xFor((long) left, from, to, pl.left, pl.width);
            Shape clip = g2.getClip();
            g2.clipRect(x, 0, ChartMath.xFor((long) right, from, to, pl.left, pl.width) - x, getHeight());
            g2.setColor(new Color(0x24ffcf3f, true));
            g2.fill(area);
            g2.setClip(clip);
        }
        g2.setStroke(new BasicStroke(mode == Mode.SPARK ? 1.2f : 1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(HI_LINE);
        g2.draw(path(highs, pl, b, from, to));
        g2.setColor(LO_LINE);
        g2.draw(path(lows, pl, b, from, to));
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_DEFAULT);
    }

    private static Path2D path(List<double[]> line, Plot pl, double[] b, long from, long to) {
        Path2D out = new Path2D.Double();
        for (double[] p : line) {
            double x = pl.left + (to <= from ? 0.5 : (p[0] - from) / (to - from)) * pl.width;
            double y = pl.top + (b[1] - p[1]) / (b[1] - b[0]) * pl.height;
            if (out.getCurrentPoint() == null) {
                out.moveTo(x, y);
            } else {
                out.lineTo(x, y);
            }
        }
        return out;
    }

    private void drawCandles(Graphics2D g2, Plot pl, double[] b, long from, long to) {
        int n = candles.size();
        long cs = Candles.candleSeconds(range);
        long end = Math.max(to, candles.get(n - 1).time + cs);
        int bodyW = Math.max(1, Math.min(14, (int) (pl.width / (double) Math.max(1, (end - from) / cs)) - 2));
        g2.setStroke(new BasicStroke(1f));
        for (Candles.Candle c : candles) {
            int x = ChartMath.xFor(c.time + cs / 2, from, end, pl.left, pl.width);
            g2.setColor(c.isUp() ? UP : DOWN);
            g2.drawLine(x, ChartMath.yFor(c.high, b[0], b[1], pl.top, pl.height),
                    x, ChartMath.yFor(c.low, b[0], b[1], pl.top, pl.height));
            int yo = ChartMath.yFor(c.open, b[0], b[1], pl.top, pl.height);
            int yc = ChartMath.yFor(c.close, b[0], b[1], pl.top, pl.height);
            g2.fillRect(x - bodyW / 2, Math.min(yo, yc), bodyW, Math.max(1, Math.abs(yo - yc)));
        }
    }

    private void drawVolume(Graphics2D g2, Plot pl, long from, long to, boolean candleMode) {
        long max = 1;
        for (Candles.Candle c : candles) {
            max = Math.max(max, c.volume);
        }
        long cs = Candles.candleSeconds(range);
        long end = Math.max(to, candles.get(candles.size() - 1).time + cs);
        int barW = Math.max(1, Math.min(14, (int) (pl.width / (double) Math.max(1, (end - from) / cs)) - 2));
        for (Candles.Candle c : candles) {
            int h = (int) Math.round(c.volume / (double) max * pl.volHeight);
            int x = ChartMath.xFor(c.time + cs / 2, from, end, pl.left, pl.width);
            if (c.hasSplit() && c.volume > 0) {
                // buy part on top, sell part below; the whole bar is the total volume
                int sellH = (int) Math.round(h * (c.sellVolume / (double) c.volume));
                int buyH = h - sellH;
                int base = pl.volTop + pl.volHeight;
                g2.setColor(VOL_BUY);
                g2.fillRect(x - barW / 2, base - h, barW, buyH);
                g2.setColor(VOL_SELL);
                g2.fillRect(x - barW / 2, base - sellH, barW, sellH);
                continue;
            }
            Color col = candleMode ? (c.isUp() ? UP : DOWN) : MUTED;
            g2.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), 120));
            g2.fillRect(x - barW / 2, pl.volTop + pl.volHeight - h, barW, h);
        }
    }

    private void drawOffer(Graphics2D g2, Plot pl, double[] b) {
        if (offerText == null) {
            return;
        }
        int y = ChartMath.yFor(offerPrice, b[0], b[1], pl.top, pl.height);
        Color c = offerSuggested ? SUGGESTED : YOURS;
        Stroke old = g2.getStroke();
        g2.setColor(c);
        g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{4f, 3f}, 0f));
        g2.drawLine(pl.left, y, pl.left + pl.width, y);
        g2.setStroke(old);
        // No text on the line; the exact price sits in a box at the right edge, in the axis column.
        g2.setFont(textFont());
        FontMetrics fm = g2.getFontMetrics();
        int ty = Math.max(fm.getHeight() / 2, Math.min(getHeight() - fm.getHeight() / 2, y));
        g2.setColor(c);
        g2.fillRect(pl.left + pl.width + px(2), ty - fm.getHeight() / 2, pl.axisWidth, fm.getHeight());
        g2.setColor(BG);
        g2.drawString(shortGp(offerPrice), pl.left + pl.width + px(4), ty + fm.getAscent() / 2 - 1);
    }

    private void drawLastTag(Graphics2D g2, Plot pl, double[] b) {
        Candles.Point first = visible.get(0);
        Candles.Point last = visible.get(visible.size() - 1);
        Double startMid = first.mid();
        Double endMid = last.mid();
        if (startMid == null || endMid == null) {
            return;
        }
        int y = ChartMath.yFor(endMid, b[0], b[1], pl.top, pl.height);
        g2.setFont(textFont());
        FontMetrics fm = g2.getFontMetrics();
        String s = shortGp(Math.round(endMid));
        g2.setColor(endMid >= startMid ? UP : DOWN);
        g2.fillRect(pl.left + pl.width + px(2), y - fm.getHeight() / 2, pl.axisWidth, fm.getHeight());
        g2.setColor(BG);
        g2.drawString(s, pl.left + pl.width + px(4), y + fm.getAscent() / 2 - 1);
    }

    private void drawTimeLabels(Graphics2D g2, Plot pl, long from, long to) {
        g2.setFont(textFont());
        g2.setColor(MUTED);
        DateTimeFormatter f = range == Range.DAYS_7 ? DAY : TIME;
        int labels = 5;
        for (int i = 0; i < labels; i++) {
            long t = from + (to - from) * i / (labels - 1);
            String s = f.format(Instant.ofEpochSecond(t));
            int x = ChartMath.xFor(t, from, to, pl.left, pl.width) - g2.getFontMetrics().stringWidth(s) / 2;
            g2.drawString(s, Math.max(0, Math.min(getWidth() - g2.getFontMetrics().stringWidth(s), x)), getHeight() - px(3));
        }
    }

    private void drawCrosshair(Graphics2D g2, Plot pl, double[] b, long from, long to) {
        if (hovered == null) {
            return;
        }
        int x = ChartMath.xFor(hovered.time, from, to, pl.left, pl.width);
        g2.setColor(FG);
        g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{3f, 3f}, 0f));
        g2.drawLine(x, pl.top, x, pl.top + pl.height + pl.volHeight);
        Double mid = hovered.mid();
        if (mid != null) {
            int y = ChartMath.yFor(Math.max(b[0], Math.min(b[1], mid)), b[0], b[1], pl.top, pl.height);
            g2.drawLine(pl.left, y, pl.left + pl.width, y);
            drawReadout(g2, pl, x, y);
        } else {
            drawReadout(g2, pl, x, pl.top + pl.height / 2);
        }
    }

    /**
     * The small hover box: time, instant buy and instant sell of the hovered point. It sits on the side of the
     * crosshair with room, and in the half of the plot away from the line, so it never covers the hovered point.
     */
    private void drawReadout(Graphics2D g2, Plot pl, int x, int pointY) {
        g2.setStroke(new BasicStroke(1f));
        g2.setFont(textFont());
        FontMetrics fm = g2.getFontMetrics();
        String t = LiveFmt.stamp(hovered.time) + " UTC";
        String hi = "Instant buy  " + (hovered.avgHigh == null ? "-" : LiveFmt.gp(hovered.avgHigh));
        String lo = "Instant sell  " + (hovered.avgLow == null ? "-" : LiveFmt.gp(hovered.avgLow));
        String vol = hovered.hasSplit()
                ? "Vol " + LiveFmt.gp(hovered.volume) + "  " + LiveFmt.gp(hovered.buyVolume) + " buy / "
                        + LiveFmt.gp(hovered.sellVolume) + " sell"
                : null;
        int pad = px(10);
        int w = Math.max(fm.stringWidth(t), Math.max(fm.stringWidth(hi), fm.stringWidth(lo))) + pad;
        if (vol != null) {
            w = Math.max(w, fm.stringWidth(vol) + pad);
        }
        int lineH = fm.getHeight();
        int h = lineH * (vol == null ? 3 : 4) + px(6);
        if (vol != null && h + px(8) > pl.height) {
            vol = null; // a short tile has no room for the volume line
            h = lineH * 3 + px(6);
        }
        if (h + px(8) > pl.height) {
            return; // too short to show a readout without covering the chart; the crosshair still shows
        }
        int gap = px(10);
        int bx = x + gap + w <= pl.left + pl.width ? x + gap : x - gap - w;
        bx = Math.max(0, Math.min(bx, getWidth() - w - 1));
        int by = pointY < pl.top + pl.height / 2 ? pl.top + pl.height - h - px(4) : pl.top + px(4);
        g2.setColor(new Color(BG.getRed(), BG.getGreen(), BG.getBlue(), 215));
        g2.fillRect(bx, by, w, h);
        g2.setColor(GRID.brighter().brighter());
        g2.drawRect(bx, by, w, h);
        int ty = by + px(3) + fm.getAscent();
        g2.setColor(MUTED);
        g2.drawString(t, bx + px(5), ty);
        g2.setColor(HI_LINE);
        g2.drawString(hi, bx + px(5), ty + lineH);
        g2.setColor(LO_LINE);
        g2.drawString(lo, bx + px(5), ty + 2 * lineH);
        if (vol != null) {
            g2.setColor(MUTED);
            g2.drawString(vol, bx + px(5), ty + 3 * lineH);
        }
    }

    /** A price in short form for the axis: 9.3K, 1.42M, or the plain number under 10,000. */
    static String shortGp(long v) {
        long a = Math.abs(v);
        if (a >= 1_000_000_000L) {
            return trim(v / 1e9) + "B";
        }
        if (a >= 1_000_000L) {
            return trim(v / 1e6) + "M";
        }
        if (a >= 10_000L) {
            return trim(v / 1e3) + "K";
        }
        return String.format(Locale.US, "%,d", v);
    }

    private static String trim(double d) {
        String s = String.format(Locale.US, "%.2f", d);
        if (s.contains(".")) {
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return s;
    }
}
