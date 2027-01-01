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
        List<double[]> highs = ChartMath.line(pts, true, 300);
        List<double[]> lows = ChartMath.line(pts, false, 300);
        double[] line = ChartMath.bounds(null, highs, lows);
        double[] candle = ChartMath.bounds(candles, highs, lows);
        assertTrue(line[0] < 80 && line[1] > 120);
        assertTrue(candle[0] < 100 && candle[0] > 80);
        assertTrue(candle[1] > 100 && candle[1] < 120);
    }

    @Test
    public void boundsIncludeOfferAndAreNullWithoutPrices() {
        List<Candles.Point> pts = Arrays.asList(p(0, 100, 100));
        double[] b = ChartMath.bounds(null, ChartMath.line(pts, true, 300), ChartMath.line(pts, false, 300), 150);
        assertTrue(b[1] > 150);
        assertNull(ChartMath.bounds(null, new ArrayList<>(), new ArrayList<>()));
    }

    @Test
    public void linePointsAreEvenlySpacedWhenHourlyPricesTurnIntoFiveMinutePrices() {
        List<Candles.Point> pts = new ArrayList<>();
        for (int h = 0; h < 20; h++) {
            pts.add(p(h * 3600, 110, 90));
        }
        for (int t = 20 * 3600; t < 30 * 3600; t += 300) {
            pts.add(p(t, 110, 90));
        }
        List<double[]> line = ChartMath.line(pts, true, 3600);
        assertEquals(31, line.size()); // one an hour, plus the newest price
        for (int i = 1; i < 29; i++) {
            assertEquals(3600, line.get(i)[0] - line.get(i - 1)[0], 0);
        }
    }

    @Test
    public void aLineNeverTakesTheOtherSidesPrice() {
        List<Candles.Point> pts = Arrays.asList(p(0, 120, 80), new Candles.Point(300, null, 82L, 1),
                new Candles.Point(600, 118L, null, 1), new Candles.Point(660, null, 81L, 0));
        for (double[] d : ChartMath.line(pts, true, 300)) {
            assertTrue(d[1] >= 118);
        }
        List<double[]> lows = ChartMath.line(pts, false, 300);
        for (double[] d : lows) {
            assertTrue(d[1] <= 82);
        }
        assertArrayEquals(new double[]{660, 81}, lows.get(lows.size() - 1), 0);
    }

    @Test
    public void aLineStartsNoEarlierThanItsOwnFirstPrice() {
        List<Candles.Point> pts = Arrays.asList(new Candles.Point(0, null, 90L, 1), p(3900, 100, 90), p(4200, 105, 95));
        List<double[]> highs = ChartMath.line(pts, true, 3600);
        assertEquals(3900, highs.get(0)[0], 0);
        assertEquals(4200, highs.get(1)[0], 0);
    }

    @Test
    public void linePointsAverageByVolumeAndEndOnTheExactNewestPrice() {
        List<Candles.Point> pts = Arrays.asList(new Candles.Point(0, 100L, 90L, 99, 99, 0),
                new Candles.Point(300, 200L, 90L, 1, 1, 0), new Candles.Point(3600, 150L, 90L, 1, 1, 0));
        List<double[]> line = ChartMath.line(pts, true, 3600);
        assertEquals(2, line.size());
        assertEquals(101, line.get(0)[1], 1e-9);
        assertArrayEquals(new double[]{3600, 150}, line.get(1), 0);
        assertTrue(ChartMath.line(new ArrayList<>(), true, 300).isEmpty());
    }

    @Test
    public void noAverageIsDroppedWhereverTheNewestPriceFallsInItsStep() {
        for (int step : new int[]{300, 900, 3600, 14400}) {
            for (int newest = 300; newest < 2 * 14400; newest += 130) {
                List<Candles.Point> pts = new ArrayList<>();
                for (int t = 0; t < newest; t += 300) {
                    pts.add(p(t, 100 + t / 300, 90));
                }
                pts.add(p(newest, 1000, 900));
                List<double[]> line = ChartMath.line(pts, true, step);
                assertTrue(line.size() >= 2); // never a lone dot, which would draw nothing
                assertArrayEquals(new double[]{newest, 1000}, line.get(line.size() - 1), 0);
                // the last average covers the prices right before the newest one
                double lastAverage = line.get(line.size() - 2)[1];
                assertTrue(lastAverage >= 100 + (newest - 1) / 300 - 1.5 * step / 300);
                for (int i = 1; i < line.size(); i++) {
                    assertTrue(line.get(i)[0] > line.get(i - 1)[0]);
                }
            }
        }
    }

    @Test
    public void lineStepNeverLeavesAShortRangeWithoutPoints() {
        for (Range r : Range.values()) {
            for (int width : new int[]{0, 10, 90, 300, 2000}) {
                assertTrue(ChartMath.lineStep(r, width, 20) <= Math.max(300, r.seconds / 12));
            }
        }
    }

    @Test
    public void lineStepKeepsPointsApart() {
        assertEquals(300, ChartMath.lineStep(Range.HOURS_6, 900, 10));
        assertEquals(1800, ChartMath.lineStep(Range.HOURS_24, 900, 10));
        assertEquals(7200, ChartMath.lineStep(Range.DAYS_7, 900, 10));
        assertEquals(3600, ChartMath.lineStep(Range.DAYS_7, 9000, 10));
        assertEquals(14400, ChartMath.lineStep(Range.DAYS_7, 90, 3));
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
