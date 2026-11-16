package com.flipassistant.ui;

import com.flipassistant.ui.graph.model.Datapoint;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GraphMathTest {

    @Test
    public void xFor_mapsTheRangeEndsToTheEdgesOfThePlot() {
        assertEquals(0f, GraphMath.xFor(1000, 1000, 2000, 231), 0.001f);
        assertEquals(230f, GraphMath.xFor(2000, 1000, 2000, 231), 0.001f);
        assertEquals(115f, GraphMath.xFor(1500, 1000, 2000, 231), 0.001f);
    }

    @Test
    public void yFor_putsTheHighestPriceAtTheTopAndTheLowestAtTheBottom() {
        assertEquals(0f, GraphMath.yFor(200, 100, 200, 220), 0.001f);
        assertEquals(220f, GraphMath.yFor(100, 100, 200, 220), 0.001f);
        assertEquals(110f, GraphMath.yFor(150, 100, 200, 220), 0.001f);
    }

    @Test
    public void timeAt_isTheInverseOfXFor() {
        long t = GraphMath.timeAt(GraphMath.xFor(1700, 1000, 2000, 231), 1000, 2000, 231);
        assertEquals(1700, t);
    }

    @Test
    public void barHeight_theBiggestBucketFillsTheWholeStrip() {
        assertEquals(70, GraphMath.barHeight(5000, 5000, 70));
        assertEquals(35, GraphMath.barHeight(2500, 5000, 70));
        assertEquals(0, GraphMath.barHeight(0, 5000, 70));
    }

    @Test
    public void barHeight_aSmallButNonZeroVolumeStillShowsOnePixel() {
        assertEquals(1, GraphMath.barHeight(1, 1_000_000, 70));
    }

    @Test
    public void maxVolume_looksOnlyAtBucketsInTheVisibleRange() {
        int[] times = {0, 300, 600, 900};
        int[] highs = {999, 10, 20, 5};
        int[] lows = {5, 30, 8, 7};
        assertEquals(20, GraphMath.maxVolume(times, highs, lows, 300, 700, 1000)); // the 300 bucket ends at 600: out
        assertEquals(999, GraphMath.maxVolume(times, highs, lows, 300, 0, 1000));
        assertEquals(1, GraphMath.maxVolume(new int[0], new int[0], new int[0], 300, 0, 1000));
    }

    @Test
    public void bucketIndexAt_findsTheBucketThatContainsTheTime() {
        int[] times = {0, 300, 600};
        assertEquals(1, GraphMath.bucketIndexAt(times, 300, 300));
        assertEquals(1, GraphMath.bucketIndexAt(times, 300, 599));
        assertEquals(-1, GraphMath.bucketIndexAt(times, 300, 900));
    }

    @Test
    public void nearest_picksTheClosestPointInTime() {
        List<Datapoint> series = Arrays.asList(
                new Datapoint(100, 5, false, Datapoint.Type.FIVE_MIN_AVERAGE),
                new Datapoint(200, 6, false, Datapoint.Type.FIVE_MIN_AVERAGE),
                new Datapoint(300, 7, false, Datapoint.Type.FIVE_MIN_AVERAGE));
        assertEquals(6, GraphMath.nearest(series, 230).price);
        assertNull(GraphMath.nearest(new ArrayList<>(), 230));
    }

    @Test
    public void parseFills_usesTheAveragePriceAndSkipsLinesThatAreNotFills() {
        List<String> lines = Arrays.asList(
                "{\"v\":1,\"ev\":\"fill\",\"ts\":1700000100,\"slot\":2,\"itemId\":960,\"side\":\"buy\",\"deltaQty\":10,\"deltaGp\":1005}",
                "{\"v\":1,\"ev\":\"fill\",\"ts\":1700000200,\"slot\":2,\"itemId\":960,\"side\":\"sell\",\"deltaQty\":3,\"deltaGp\":330}",
                "{\"v\":1,\"ev\":\"offer\",\"ts\":1700000300,\"itemId\":960,\"side\":\"buy\"}",
                "not json at all \"fill\"",
                "{\"v\":1,\"ev\":\"fill\",\"ts\":1700000400,\"itemId\":960,\"side\":\"buy\",\"deltaQty\":0,\"deltaGp\":5}");
        List<GraphMath.OwnFill> fills = GraphMath.parseFills(lines);
        assertEquals(2, fills.size());
        assertTrue(fills.get(0).buy);
        assertEquals(1700000100L, fills.get(0).time);
        assertEquals(101L, fills.get(0).avgPrice); // 1005 / 10 = 100.5 rounds to 101
        assertFalse(fills.get(1).buy);
        assertEquals(110L, fills.get(1).avgPrice);
        assertEquals(960, fills.get(1).itemId);
    }

    @Test
    public void visibleFills_dropsOtherItemsAndFillsOutsideTheRange() {
        List<GraphMath.OwnFill> all = Arrays.asList(
                new GraphMath.OwnFill(960, true, 1000, 100, 1),
                new GraphMath.OwnFill(960, false, 2000, 110, 1),
                new GraphMath.OwnFill(960, true, 3000, 100, 1),
                new GraphMath.OwnFill(1515, true, 1500, 400, 1));
        List<GraphMath.OwnFill> visible = GraphMath.visibleFills(all, 960, 1000, 2000);
        assertEquals(2, visible.size());
        assertEquals(1000, visible.get(0).time);
        assertEquals(2000, visible.get(1).time);
    }

    @Test
    public void fillMarker_landsAtTheFillsAveragePriceAndTime() {
        GraphMath.OwnFill fill = GraphMath.parseFills(Arrays.asList(
                "{\"ev\":\"fill\",\"ts\":1500,\"itemId\":960,\"side\":\"buy\",\"deltaQty\":2,\"deltaGp\":300}")).get(0);
        assertEquals(115f, GraphMath.xFor(fill.time, 1000, 2000, 231), 0.001f);
        assertEquals(110f, GraphMath.yFor(fill.avgPrice, 50, 250, 220), 0.5f); // 150 is the middle of 50..250
    }

    // ---------------------------------------------------------------- trading-app style axes and labels

    @Test
    public void niceTicks_smallRangePicksStepsOfTwo() {
        long[] ticks = GraphMath.niceTicks(107, 119);
        assertArrayEquals(new long[]{108, 110, 112, 114, 116, 118}, ticks);
        assertEquals(2, GraphMath.niceStep(107, 119));
    }

    @Test
    public void niceTicks_bigPricesUseOneTwoTwoPointFiveOrFiveSteps() {
        // 1.40M to 1.50M: 25K steps give five lines (1.40M, 1.425M, 1.45M, 1.475M, 1.50M)
        assertEquals(25_000, GraphMath.niceStep(1_400_000, 1_500_000));
        assertEquals(5, GraphMath.niceTicks(1_400_000, 1_500_000).length);
        // a 10K-wide window around 1.4M: 2.5K steps
        assertEquals(2_500, GraphMath.niceStep(1_402_000, 1_412_500));
        // a 2K-wide window: 500 steps
        assertEquals(500, GraphMath.niceStep(1_401_000, 1_403_000));
        // 20K to 60K: 10K steps; 100K to 400K: 100K steps
        assertEquals(10_000, GraphMath.niceStep(20_000, 60_000));
        assertEquals(100_000, GraphMath.niceStep(100_000, 400_000));
    }

    @Test
    public void niceTicks_neverAllBunchedOrEmpty() {
        assertArrayEquals(new long[]{5}, GraphMath.niceTicks(5, 5));
        for (long[] r : new long[][]{{1, 3}, {99, 101}, {0, 1_000_000_000L}, {2_000_000_000L, 2_147_000_000L}}) {
            int n = GraphMath.niceTicks(r[0], r[1]).length;
            assertTrue("ticks for " + r[0] + ".." + r[1] + " = " + n, n >= 2 && n <= 7);
        }
    }

    @Test
    public void compact_formatsLikeATradingApp() {
        assertEquals("999", GraphMath.compact(999));
        assertEquals("1.2K", GraphMath.compact(1_200));
        assertEquals("12.5K", GraphMath.compact(12_500));
        assertEquals("125K", GraphMath.compact(125_000));
        assertEquals("1.42M", GraphMath.compact(1_420_000));
        assertEquals("2.1B", GraphMath.compact(2_100_000_000L));
        assertEquals("1M", GraphMath.compact(999_999));
        assertEquals("0", GraphMath.compact(0));
        assertEquals("-1.5K", GraphMath.compact(-1_500));
    }

    @Test
    public void compact_withMoreDigitsKeepsNearbyTicksApart() {
        assertEquals("1.43M", GraphMath.compact(1_425_000, 3));
        assertEquals("1.425M", GraphMath.compact(1_425_000, 4));
        assertEquals("1.4M", GraphMath.compact(1_425_000, 2));
        // gridline labels get as many digits as the ticks need, so 1.425M is not shown as 1.43M
        assertArrayEquals(new String[]{"1.4M", "1.425M", "1.45M", "1.475M", "1.5M"},
                GraphMath.tickLabels(GraphMath.niceTicks(1_400_000, 1_500_000), 3));
        assertArrayEquals(new String[]{"108", "110", "112"}, GraphMath.tickLabels(new long[]{108, 110, 112}, 3));
    }

    @Test
    public void timeLabel_isHourMinuteUpToADayAndWeekdayForSevenDays() {
        java.time.ZoneId utc = java.time.ZoneId.of("UTC");
        long t = java.time.ZonedDateTime.of(2026, 10, 28, 12, 35, 0, 0, utc).toEpochSecond(); // a Wednesday
        assertEquals("12:35", GraphMath.timeLabel(t, 3600, utc));
        assertEquals("12:35", GraphMath.timeLabel(t, 6 * 3600, utc));
        assertEquals("12:35", GraphMath.timeLabel(t, 24 * 3600, utc));
        assertEquals("Wed 12:35", GraphMath.timeLabel(t, 7 * 24 * 3600, utc));
        // local time: Sydney is 11 hours ahead of UTC on that date
        assertEquals("23:35", GraphMath.timeLabel(t, 3600, java.time.ZoneId.of("Australia/Sydney")));
    }

    @Test
    public void timeTicks_landOnRoundLocalTimes() {
        java.time.ZoneId utc = java.time.ZoneId.of("UTC");
        long xMax = java.time.ZonedDateTime.of(2026, 10, 28, 12, 35, 0, 0, utc).toEpochSecond();
        long[] ticks = GraphMath.timeTicks(xMax - 6 * 3600, xMax, 5, 0);
        assertTrue(ticks.length >= 3 && ticks.length <= 5);
        for (long t : ticks) {
            assertEquals(0, t % 3600);
            assertTrue(t > xMax - 6 * 3600 && t <= xMax);
        }
        // a local offset of 30 minutes shifts the round marks with it
        long[] shifted = GraphMath.timeTicks(0, 3600 * 5, 5, 1800);
        assertTrue(shifted.length >= 3);
        for (long t : shifted) {
            assertEquals(0, (t + 1800) % 3600);
        }
        assertTrue(GraphMath.timeTicks(xMax - 7 * 86400L, xMax, 5, 0).length >= 3);
        assertTrue(GraphMath.timeTicks(xMax - 3600, xMax, 5, 0).length >= 3);
    }

    @Test
    public void axisWidth_isTheWidestLabelPlusPadding() {
        assertEquals(46, GraphMath.axisWidth(new int[]{30, 38, 22}, 8));
        assertEquals(8, GraphMath.axisWidth(new int[0], 8));
    }

    @Test
    public void spreadTags_pushesOverlappingTagsApartInsideTheBounds() {
        int[] ys = GraphMath.spreadTags(new int[]{100, 102, 104}, 18, 0, 300);
        for (int i = 1; i < ys.length; i++) {
            assertTrue(ys[i] - ys[i - 1] >= 18);
        }
        int[] edge = GraphMath.spreadTags(new int[]{290, 295, 299}, 18, 0, 300);
        assertTrue(edge[2] <= 300);
        assertTrue(edge[2] - edge[1] >= 18 && edge[1] - edge[0] >= 18);
        assertArrayEquals(new int[]{50, 150}, GraphMath.spreadTags(new int[]{50, 150}, 18, 0, 300));
    }

    @Test
    public void readout_isOneLineOfTimePricesAndVolumes() {
        assertEquals("12:35 · H 116 · L 110 · Vol 1.4K buy / 3.2K sell",
                GraphMath.readout("12:35", 116L, 110L, 1_400L, 3_200L));
        assertEquals("12:35 · H - · L 110 · Vol - buy / - sell",
                GraphMath.readout("12:35", null, 110L, null, null));
        assertEquals("12:35 · H 116 · L 110", GraphMath.readoutPrices("12:35", 116L, 110L));
        assertEquals("Vol 1.4K buy / 3.2K sell", GraphMath.readoutVolume(1_400L, 3_200L));
    }

    @Test
    public void formatChange_usesAPlusSignAndATrueMinus() {
        assertEquals("+2.0%", GraphMath.formatChange(0.02));
        assertEquals("−1.4%", GraphMath.formatChange(-0.014));
        assertEquals("0.0%", GraphMath.formatChange(0.0001));
    }

    @Test
    public void priceAt_isTheInverseOfYFor() {
        float y = GraphMath.yFor(137, 100, 200, 220);
        assertEquals(137, GraphMath.priceAt(y, 100, 200, 220));
    }

    @Test
    public void zoomWindow_keepsTheTimeUnderTheMouseFixed() {
        long[] w = GraphMath.zoomWindow(1000, 2000, 1250, 0.8, 100, 0, 3000);
        assertEquals(800, w[1] - w[0]);
        assertEquals(1050, w[0]);
        // the anchor stays a quarter of the way into the window
        assertEquals(0.25, (1250 - w[0]) / (double) (w[1] - w[0]), 0.001);
        long[] out = GraphMath.zoomWindow(w[0], w[1], 1250, 1.25, 100, 0, 3000);
        assertEquals(1000, out[0]);
        assertEquals(2000, out[1]);
    }

    @Test
    public void zoomWindow_clampsAtTheMinimumSpanAndAtTheFullSeries() {
        long[] in = {1000, 2000};
        for (int i = 0; i < 40; i++) {
            in = GraphMath.zoomWindow(in[0], in[1], 1500, 0.8, 600, 0, 3000);
        }
        assertEquals(600, in[1] - in[0]);
        long[] out = {1000, 2000};
        for (int i = 0; i < 40; i++) {
            out = GraphMath.zoomWindow(out[0], out[1], 1500, 1.25, 600, 500, 3000);
        }
        assertEquals(500, out[0]);
        assertEquals(3000, out[1]);
    }

    @Test
    public void panWindow_clampsAtBothEnds() {
        long[] left = GraphMath.panWindow(1000, 2000, -5000, 500, 3000);
        assertEquals(500, left[0]);
        assertEquals(1500, left[1]);
        long[] right = GraphMath.panWindow(1000, 2000, 5000, 500, 3000);
        assertEquals(2000, right[0]);
        assertEquals(3000, right[1]);
        long[] mid = GraphMath.panWindow(1000, 2000, 300, 500, 3000);
        assertEquals(1300, mid[0]);
        assertEquals(2300, mid[1]);
    }

    @Test
    public void pinnedWindow_followsNewDataAndAnUnpinnedOneDoesNot() {
        assertTrue(GraphMath.isPinned(3000, 3000));
        assertFalse(GraphMath.isPinned(2500, 3000));
        assertArrayEquals(new long[]{2060, 3060}, GraphMath.followWindow(true, 2000, 3000, 3060));
        assertArrayEquals(new long[]{1000, 2000}, GraphMath.followWindow(false, 1000, 2000, 3060));
    }

    @Test
    public void zoomWindow_zoomingOutFromTheRightEdgeStaysPinned() {
        long[] w = GraphMath.zoomWindow(2000, 3000, 3000, 1.25, 100, 0, 3000);
        assertEquals(3000, w[1]);
        assertTrue(GraphMath.isPinned(w[1], 3000));
    }

    @Test
    public void offerLabel_showsPriceAndQuantityForAFreshOffer() {
        assertEquals("Your buy 2,670 × 1,385", GraphMath.offerLabel(true, 2670, 1385, 0));
        assertEquals("Your sell 733 × 1,200", GraphMath.offerLabel(false, 733, 1200, 0));
    }

    @Test
    public void offerLabel_showsTheProgressOfAPartlyFilledOffer() {
        assertEquals("Your buy 2,670 · 1,054/1,385", GraphMath.offerLabel(true, 2670, 1385, 1054));
        assertEquals("Your sell 733 · 1/1,200", GraphMath.offerLabel(false, 733, 1200, 1));
    }

    @Test
    public void offerLabel_aFullyFilledOfferShowsTheQuantityAndAnUnknownQuantityJustThePrice() {
        assertEquals("Your buy 2,670 × 1,385", GraphMath.offerLabel(true, 2670, 1385, 1385));
        assertEquals("Your sell 733", GraphMath.offerLabel(false, 733, 0, 0));
    }

    @Test
    public void hoverBoxOrigin_sitsBelowRightOfTheCursorAndFlipsAtTheRightAndBottomEdges() {
        // room on both sides: 12 px right of and below the cursor
        assertArrayEquals(new int[]{112, 62}, GraphMath.hoverBoxOrigin(100, 50, 80, 40, 0, 0, 400, 200));
        // not enough room to the right: flips to the left of the cursor
        assertArrayEquals(new int[]{340 - 12 - 80, 62}, GraphMath.hoverBoxOrigin(340, 50, 80, 40, 0, 0, 400, 200));
        // not enough room below: flips above the cursor
        assertArrayEquals(new int[]{112, 150 - 12 - 40}, GraphMath.hoverBoxOrigin(100, 150, 80, 40, 0, 0, 400, 200));
        // both at once, and a box wider than the room is kept inside the area
        assertArrayEquals(new int[]{340 - 12 - 80, 150 - 12 - 40}, GraphMath.hoverBoxOrigin(340, 150, 80, 40, 0, 0, 400, 200));
        assertArrayEquals(new int[]{0, 62}, GraphMath.hoverBoxOrigin(10, 50, 80, 40, 0, 0, 90, 200));
    }

    @Test
    public void hoverLines_useFullNumbersAndShortenToThreeLines() {
        GraphMath.OwnFill fill = new GraphMath.OwnFill(1, true, 1000, 2_620_000L, 1054);
        assertEquals(Arrays.asList("Wed 18:44", "High 2,763,000", "Low 2,681,000", "Vol 297 buy / 93 sell",
                "Your buy 1,054 @ 2,620,000"),
                GraphMath.hoverLines("Wed 18:44", 2_763_000L, 2_681_000L, 297L, 93L, fill, false));
        assertEquals(Arrays.asList("Wed 18:44", "H 2,763,000 · L 2,681,000", "Vol 297 buy / 93 sell"),
                GraphMath.hoverLines("Wed 18:44", 2_763_000L, 2_681_000L, 297L, 93L, fill, true));
        assertEquals(Arrays.asList("18:44", "High -", "Low 5", "Vol - buy / - sell"),
                GraphMath.hoverLines("18:44", null, 5L, null, null, null, false));
        assertEquals("Your sell 2 @ 1,500",
                GraphMath.hoverLines("t", 1L, 1L, 1L, 1L, new GraphMath.OwnFill(1, false, 1, 1500, 2), false).get(4));
    }

    @Test
    public void nearestMarker_picksTheClosestWithinSixPixelsElseNone() {
        int[] xs = {100, 104, 200};
        int[] ys = {50, 50, 50};
        assertEquals(1, GraphMath.nearestMarker(xs, ys, 105, 52, 6));
        assertEquals(0, GraphMath.nearestMarker(xs, ys, 98, 50, 6));
        assertEquals(-1, GraphMath.nearestMarker(xs, ys, 150, 50, 6));
        assertEquals(-1, GraphMath.nearestMarker(xs, ys, 207, 50, 6));
        assertEquals(2, GraphMath.nearestMarker(xs, ys, 206, 50, 6));
    }
}
