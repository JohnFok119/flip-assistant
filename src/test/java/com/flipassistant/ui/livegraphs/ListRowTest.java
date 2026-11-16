package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class ListRowTest {

    private static Candles.Point pt(long t, Long hi, Long lo, long vol) {
        return new Candles.Point(t, hi, lo, vol);
    }

    @Test
    public void movesCompareNewestPointWithThePreviousOne() {
        TileModel m = new TileModel();
        m.itemId = 4151;
        m.range = Range.HOURS_6;
        List<Candles.Point> pts = new ArrayList<>();
        pts.add(pt(1000, 1200L, 1000L, 5));
        pts.add(pt(1300, 1190L, 1010L, 6));
        m.points = pts;
        ListRow r = ListRow.of(m);
        assertEquals(-1, r.sellMove);
        assertEquals(1, r.buyMove);
        assertEquals(Long.valueOf(1010), r.buyAt);
        assertEquals(Long.valueOf(1190), r.sellAt);
        assertEquals(11, r.volume1h);
        assertNotNull(r.margin);
    }

    @Test
    public void latestQuoteWinsOverTheLastPointAndNoDataGivesNulls() {
        TileModel m = new TileModel();
        m.range = Range.HOURS_6;
        m.high = 500L;
        m.low = 400L;
        ListRow r = ListRow.of(m);
        assertEquals(Long.valueOf(400), r.buyAt);
        assertEquals(Long.valueOf(500), r.sellAt);
        assertNull(r.last);
        assertNull(r.change);
        assertEquals(0, r.buyMove);
    }

    @Test
    public void priceWithMoveShowsArrow() {
        assertEquals("▲ 1,200", ListRow.priceWithMove(1200L, 1));
        assertEquals("▼ 900", ListRow.priceWithMove(900L, -1));
        assertEquals("50", ListRow.priceWithMove(50L, 0));
        assertEquals("-", ListRow.priceWithMove(null, 1));
    }
}
