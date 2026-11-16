package com.flipassistant.ui.livegraphs;

import javax.swing.JLabel;

/** One text line under the chart header: O/H/L/C and 1h volume, or the hovered point while the mouse is on the chart. */
public class OhlcStrip extends JLabel {

    private String normal = " ";

    public OhlcStrip() {
        super(" ");
        setForeground(LiveGraphsTheme.MUTED);
        setFont(LiveGraphsTheme.smallFont());
    }

    /** The window zoom: the strip's text grows with it. */
    void setScale(double scale) {
        setFont(LiveGraphsTheme.smallFont(scale));
    }

    /** Sets the default text from the visible points; clears it when there are none. */
    public void setSummary(java.util.List<Candles.Point> visible, long volume1h) {
        long[] o = QuoteData.ohlc(visible);
        normal = o == null ? " " : LiveFmt.ohlcText(o[0], o[1], o[2], o[3], volume1h);
        setText(normal);
    }

    /** Shows the hovered point; null puts the default text back. */
    public void setHover(Candles.Point p) {
        if (p == null) {
            setText(normal);
        } else {
            setText(LiveFmt.hoverText(p.time, p.avgHigh, p.avgLow, p.volume));
        }
    }
}
