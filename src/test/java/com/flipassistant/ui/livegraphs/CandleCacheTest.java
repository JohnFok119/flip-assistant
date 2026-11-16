package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

public class CandleCacheTest {

    private static List<Candles.Point> series(int n) {
        List<Candles.Point> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            pts.add(new Candles.Point(i * 300L, 110L + i, 100L + i, 10, 6, 4));
        }
        return pts;
    }

    @Test
    public void buildsOpenHighLowCloseFromTheMidOfEachPointAndSumsTheVolume() {
        CandleCache cache = new CandleCache();
        // 1h range: 5 minute candles, one point each, mids 105, 106, 107
        List<Candles.Candle> c = cache.get(series(3), Range.HOUR_1).candles;
        assertEquals(3, c.size());
        assertEquals(105.0, c.get(0).open, 0);
        assertEquals(105.0, c.get(0).close, 0);
        assertEquals(105.0, c.get(1).open, 0); // opens at the previous close
        assertEquals(106.0, c.get(1).close, 0);
        assertEquals(10, c.get(2).volume);
    }

    @Test
    public void theSameSeriesAndRangeIsBuiltOnceAndReused() {
        CandleCache cache = new CandleCache();
        List<Candles.Point> pts = series(40);
        CandleCache.Built first = cache.get(pts, Range.HOURS_6);
        assertSame(first, cache.get(pts, Range.HOURS_6));
        assertEquals(1, cache.builds());
    }

    @Test
    public void aNewRangeOrANewSeriesIsBuiltAgain() {
        CandleCache cache = new CandleCache();
        List<Candles.Point> pts = series(40);
        CandleCache.Built a = cache.get(pts, Range.HOURS_6);
        assertNotSame(a, cache.get(pts, Range.HOUR_1));
        List<Candles.Point> longer = series(41);
        assertNotSame(a, cache.get(longer, Range.HOURS_6));
        assertEquals(3, cache.builds());
    }

    @Test
    public void switchingTheChartStyleDoesNotBuildAgain() {
        List<Candles.Point> pts = series(40);
        LiveChart chart = ChartFactory.create(LiveChart.Mode.TILE);
        chart.setRange(Range.HOURS_6);
        chart.setPoints(pts);
        int before = CandleCache.SHARED.builds();
        chart.setStyle(LiveChart.Style.CANDLES);
        chart.setStyle(LiveChart.Style.LINE);
        chart.setRange(Range.HOURS_6);
        chart.setPoints(pts);
        assertEquals(before, CandleCache.SHARED.builds());
    }
}
