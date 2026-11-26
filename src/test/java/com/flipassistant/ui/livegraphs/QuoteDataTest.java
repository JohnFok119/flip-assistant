package com.flipassistant.ui.livegraphs;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class QuoteDataTest {

    @Test
    public void offerMarginUsesTheOfferPriceNotTheOtherSide() {
        // item 1000 pays 2% tax; 2% of 1100 is 22
        assertEquals(Long.valueOf(1100 - 22 - 900), QuoteData.offerMargin(true, 1100L, 1000L, 900, 1000));
        // a sell at 1100 against a cost of 1000 (latest low standing in)
        assertEquals(Long.valueOf(1100 - 22 - 1000), QuoteData.offerMargin(false, 1200L, 1000L, 1100, 1000));
        assertNull(QuoteData.offerMargin(true, null, 1000L, 900, 1000));
        assertNull(QuoteData.offerMargin(false, 1100L, null, 900, 1000));
    }

    @Test
    public void marginTakesTaxOffTheSellSide() {
        // 2% of 1000 = 20 for an ordinary item (id 2)
        assertEquals(Long.valueOf(1000 - 20 - 900), QuoteData.marginAfterTax(1000L, 900L, 2));
        assertEquals(Long.valueOf(20), QuoteData.taxOn(1000L, 2));
    }

    @Test
    public void missingSideGivesNull() {
        assertNull(QuoteData.marginAfterTax(null, 900L, 2));
        assertNull(QuoteData.marginAfterTax(1000L, null, 2));
        assertNull(QuoteData.roiPct(1000L, null, 2));
        assertNull(QuoteData.expectedProfit(null, 5));
    }

    @Test
    public void expectedProfitMultipliesByQuantity() {
        assertEquals(Long.valueOf(800), QuoteData.expectedProfit(40L, 20));
    }

    @Test
    public void recentIsNewestFirstWithMoveDirection() {
        List<Candles.Point> pts = new ArrayList<>();
        pts.add(new Candles.Point(0, 100L, 90L, 5));
        pts.add(new Candles.Point(300, 110L, 95L, 6));
        pts.add(new Candles.Point(600, 105L, 95L, 7));
        pts.add(new Candles.Point(900, 105L, 96L, 8));
        List<QuoteData.Row> rows = QuoteData.recent(pts, 3);
        assertEquals(3, rows.size());
        assertEquals(900, rows.get(0).time);
        assertEquals(0, rows.get(0).highMove);
        assertEquals(-1, rows.get(1).highMove);
        assertEquals(1, rows.get(2).highMove);
    }

    @Test
    public void recentCapsAtMaxAndHandlesEmpty() {
        List<Candles.Point> pts = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            pts.add(new Candles.Point(i * 300L, 100L, 90L, 1));
        }
        assertEquals(QuoteData.RECENT_ROWS, QuoteData.recent(pts, QuoteData.RECENT_ROWS).size());
        assertEquals(0, QuoteData.recent(null, 14).size());
    }

    @Test
    public void volumeLastHourSumsTwelvePoints() {
        List<Candles.Point> pts = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            pts.add(new Candles.Point(i * 300L, 100L, 90L, 10));
        }
        assertEquals(120, QuoteData.volumeLastHour(pts));
    }

    @Test
    public void ohlcUsesMidLine() {
        List<Candles.Point> pts = new ArrayList<>();
        pts.add(new Candles.Point(0, 110L, 90L, 1));
        pts.add(new Candles.Point(300, 130L, 110L, 1));
        pts.add(new Candles.Point(600, null, 80L, 1));
        long[] o = QuoteData.ohlc(pts);
        assertEquals(100, o[0]);
        assertEquals(120, o[1]);
        assertEquals(80, o[2]);
        assertEquals(80, o[3]);
        assertNull(QuoteData.ohlc(new ArrayList<>()));
    }
}
