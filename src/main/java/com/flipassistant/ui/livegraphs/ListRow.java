package com.flipassistant.ui.livegraphs;

import java.util.List;

/** Pure: the numbers of one List view row, worked out from a tile model. */
final class ListRow {

    final int itemId;
    final String name;
    final java.awt.Image icon;
    final LiveGraphsTheme.Status status;
    final String statusLine;
    /** Latest mid price of the visible range; null without data. */
    final Long last;
    /** Change of the mid price over the visible range, in percent. */
    final Double change;
    final Long buyAt;
    /** +1, -1 or 0: the move of the low since the previous 5m point. */
    final int buyMove;
    final Long sellAt;
    final int sellMove;
    final Long margin;
    final long volume1h;
    final Long limit;
    /** Profit of one high alch cast when it beats the flip; null for no note. */
    final Long alchEach;
    final List<Candles.Point> points;

    private ListRow(TileModel m) {
        itemId = m.itemId;
        name = m.name;
        icon = m.icon;
        status = m.status;
        statusLine = m.statusLine;
        points = m.points;
        long[] o = QuoteData.ohlc(ChartMath.window(m.points, m.range.seconds));
        last = o == null ? null : o[3];
        change = o == null ? null : LiveFmt.changePct(o[0], o[3]);
        List<QuoteData.Row> recent = QuoteData.recent(m.points, 2);
        int lowMove = 0;
        int highMove = 0;
        if (recent.size() == 2) {
            QuoteData.Row now = recent.get(0);
            QuoteData.Row before = recent.get(1);
            highMove = now.highMove;
            if (now.low != null && before.low != null) {
                lowMove = Long.compare(now.low, before.low);
            }
        }
        buyAt = m.low != null ? m.low : (recent.isEmpty() ? null : recent.get(0).low);
        sellAt = m.high != null ? m.high : (recent.isEmpty() ? null : recent.get(0).high);
        buyMove = lowMove;
        sellMove = highMove;
        margin = QuoteData.marginAfterTax(sellAt, buyAt, m.itemId);
        volume1h = QuoteData.volumeLastHour(m.points);
        limit = m.limit;
        alchEach = m.alchEach;
    }

    static ListRow of(TileModel m) {
        return new ListRow(m);
    }

    /** "▲ 1,200", "▼ 1,100" or the plain price; "-" for none. */
    static String priceWithMove(Long price, int move) {
        if (price == null) {
            return "-";
        }
        String arrow = move > 0 ? "▲ " : move < 0 ? "▼ " : "";
        return arrow + LiveFmt.gp(price);
    }
}
