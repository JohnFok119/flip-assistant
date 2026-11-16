package com.flipassistant.ui.livegraphs;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ChartMathTest {

    private static Candles.Point p(long t, long hi, long lo) {
        return new Candles.Point(t, hi, lo, 1);
    }

    @Test
    public void windowKeepsOnlyTheLastRange() {
        List<Candles.Point> pts = Arrays.asList(p(0, 10, 10), p(1000, 10, 10), p(4000, 10, 10), p(4600, 10, 10));
        List<Candles.Point> w = ChartMath.window(pts, 3600);
        assertEquals(3, w.size());
        assertEquals(1000, w.get(0).time);
        assertTrue(ChartMath.window(new ArrayList<>(), 3600).isEmpty());
    }

    @Test
    public void boundsUseWicksInCandleModeAndBothSidesInLineMode() {
        List<Candles.Point> pts = Arrays.asList(p(0, 120, 80), p(300, 110, 90));
        List<Candles.Candle> candles = Candles.build(pts, 300);
        double[] line = ChartMath.bounds(candles, pts, false);
        double[] candle = ChartMath.bounds(candles, pts, true);
        assertTrue(line[0] < 80 && line[1] > 120);
        assertTrue(candle[0] < 100 && candle[0] > 80);
        assertTrue(candle[1] > 100 && candle[1] < 120);
    }

    @Test
    public void boundsIncludeOfferAndAreNullWithoutPrices() {
        List<Candles.Point> pts = Arrays.asList(p(0, 100, 100));
        double[] b = ChartMath.bounds(Candles.build(pts, 300), pts, false, 150);
        assertTrue(b[1] > 150);
        assertNull(ChartMath.bounds(new ArrayList<>(), new ArrayList<>(), true));
    }

    @Test
    public void yAndXMapEdges() {
        assertEquals(10, ChartMath.yFor(200, 100, 200, 10, 80));
        assertEquals(90, ChartMath.yFor(100, 100, 200, 10, 80));
        assertEquals(50, ChartMath.yFor(5, 5, 5, 10, 80));
        assertEquals(20, ChartMath.xFor(0, 0, 100, 20, 200));
        assertEquals(220, ChartMath.xFor(100, 0, 100, 20, 200));
    }

    @Test
    public void nearestIndexPicksClosest() {
        assertEquals(1, ChartMath.nearestIndex(new int[]{0, 50, 100}, 60));
        assertEquals(-1, ChartMath.nearestIndex(new int[0], 5));
    }

    @Test
    public void offerLabels() {
        assertEquals("BUY 3,106 @ 144", ChartMath.offerLabel("BUY", 3106, 144));
        assertEquals("SUGGESTED 9,180", ChartMath.suggestedLabel(9180));
        assertArrayEquals(new int[]{1}, new int[]{1});
    }
}
