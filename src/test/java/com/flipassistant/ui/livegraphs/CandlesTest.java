package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;
import com.flipassistant.ui.livegraphs.Candles.Candle;
import com.flipassistant.ui.livegraphs.Candles.Point;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CandlesTest {

    private static List<Point> fiveMinPoints(int n) {
        List<Point> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            pts.add(new Point(i * 300L, 110L + i, 90L + i, 10));
        }
        return pts;
    }

    @Test
    public void candleSeconds_perRange() {
        assertEquals(300, Candles.candleSeconds(Range.HOUR_1));
        assertEquals(900, Candles.candleSeconds(Range.HOURS_6));
        assertEquals(3600, Candles.candleSeconds(Range.HOURS_24));
        assertEquals(14400, Candles.candleSeconds(Range.DAYS_7));
    }

    @Test
    public void build_countsPerRange() {
        assertEquals(12, Candles.build(fiveMinPoints(12), Candles.candleSeconds(Range.HOUR_1)).size());
        assertEquals(24, Candles.build(fiveMinPoints(72), Candles.candleSeconds(Range.HOURS_6)).size());
        assertEquals(24, Candles.build(fiveMinPoints(288), Candles.candleSeconds(Range.HOURS_24)).size());
        List<Point> hourly = new ArrayList<>();
        for (int i = 0; i < 168; i++) {
            hourly.add(new Point(i * 3600L, 100L, 100L, 1));
        }
        assertEquals(42, Candles.build(hourly, Candles.candleSeconds(Range.DAYS_7)).size());
    }

    @Test
    public void build_chainsOpenToPreviousCloseAndUsesMidsForWicks() {
        List<Point> pts = Arrays.asList(
                new Point(0, 110L, 90L, 5), new Point(300, 140L, 120L, 5), new Point(600, 120L, 100L, 5),
                new Point(900, 130L, 110L, 7), new Point(1200, 100L, 80L, 7), new Point(1500, 115L, 95L, 7));
        List<Candle> c = Candles.build(pts, 900);
        assertEquals(2, c.size());
        assertEquals(100, c.get(0).open, 1e-9);
        assertEquals(130, c.get(0).high, 1e-9);
        assertEquals(100, c.get(0).low, 1e-9);
        assertEquals(110, c.get(0).close, 1e-9);
        assertEquals(15, c.get(0).volume);
        assertEquals(110, c.get(1).open, 1e-9);
        assertEquals(120, c.get(1).high, 1e-9);
        assertEquals(90, c.get(1).low, 1e-9);
        assertEquals(105, c.get(1).close, 1e-9);
        assertEquals(21, c.get(1).volume);
        assertTrue(c.get(0).isUp());
        assertFalse(c.get(1).isUp());
    }

    @Test
    public void build_nullSideUsesTheOtherAndBothNullIsSkipped() {
        List<Point> pts = Arrays.asList(
                new Point(0, null, 90L, 1), new Point(300, null, null, 99), new Point(600, 110L, null, 1));
        List<Candle> c = Candles.build(pts, 900);
        assertEquals(1, c.size());
        assertEquals(90, c.get(0).open, 1e-9);
        assertEquals(110, c.get(0).close, 1e-9);
        assertEquals(2, c.get(0).volume);
    }

    @Test
    public void axisValues_areNiceAndInsideTheRange() {
        for (long x : Candles.axisValues(100, 200, 3)) {
            assertTrue(x >= 100 && x <= 200);
        }
        assertEquals(6, Candles.axisValues(0, 1000, 6).size());
        assertEquals(Arrays.asList(5L), Candles.axisValues(5, 5, 3));
    }

    @Test
    public void candleVolumeSplit_sumsBuyAndSell_andIsUnknownWhenAPointHasNone() {
        List<Point> split = Arrays.asList(new Point(0, 110L, 90L, 50, 30, 20), new Point(300, 112L, 92L, 30, 10, 20));
        List<Candle> a = Candles.build(split, 900);
        assertEquals(1, a.size());
        assertEquals(80, a.get(0).volume);
        assertEquals(40, a.get(0).buyVolume);
        assertEquals(40, a.get(0).sellVolume);
        assertTrue(a.get(0).hasSplit());

        List<Point> mixed = Arrays.asList(new Point(0, 110L, 90L, 50, 30, 20), new Point(300, 112L, 92L, 30));
        assertFalse(Candles.build(mixed, 900).get(0).hasSplit());
    }
}
