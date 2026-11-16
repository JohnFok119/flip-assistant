package com.flipassistant.ui.livegraphs;

import com.flipassistant.model.OfferStatus;
import com.flipassistant.ui.graph.model.Datapoint;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class CardsDataTest {

    private static Datapoint dp(int t, long price, boolean low) {
        return new Datapoint(t, price, low, Datapoint.Type.INSTA_SELL_BUY);
    }

    @Test
    public void seriesPointsMergeBySortedTimeAndKeepNullSides() {
        Map<Long, Long> vol = new HashMap<>();
        vol.put(300L, 7L);
        List<Candles.Point> pts = SeriesPoints.build(
                Arrays.asList(dp(300, 110, false), dp(600, 120, false)),
                Arrays.asList(dp(300, 100, true), dp(900, 90, true)), vol);
        assertEquals(3, pts.size());
        assertEquals(300, pts.get(0).time);
        assertEquals(Long.valueOf(110), pts.get(0).avgHigh);
        assertEquals(Long.valueOf(100), pts.get(0).avgLow);
        assertEquals(7, pts.get(0).volume);
        assertNull(pts.get(1).avgLow);
        assertEquals(0, pts.get(1).volume);
        assertNull(pts.get(2).avgHigh);
        assertEquals(Long.valueOf(90), pts.get(2).avgLow);
    }

    @Test
    public void statusPriority() {
        assertEquals(LiveGraphsTheme.Status.BUYING, TileText.status(OfferStatus.BUY, true, true, true));
        assertEquals(LiveGraphsTheme.Status.SELLING, TileText.status(OfferStatus.SELL, false, false, false));
        assertEquals(LiveGraphsTheme.Status.SUGGESTED, TileText.status(OfferStatus.EMPTY, true, true, true));
        assertEquals(LiveGraphsTheme.Status.PINNED, TileText.status(null, false, true, true));
        assertEquals(LiveGraphsTheme.Status.FLIPPED, TileText.status(null, false, false, true));
        assertNull(TileText.status(null, false, false, false));
    }

    @Test
    public void statusLines() {
        assertEquals("Buying 4,160 @ 144 · 25%", TileText.offerLine(true, 4160, 144, 1040));
        assertEquals("Selling 10 @ 5 · 0%", TileText.offerLine(false, 10, 5, 0));
        assertEquals("Buy 1,200 @ 9,180 · +45K", TileText.suggestionLine(true, 1200, 9180, 45000.0));
        assertEquals("Sell 3 @ 7", TileText.suggestionLine(false, 3, 7, null));
        assertEquals("Last flip +97K", TileText.flipLine(97000));
        assertEquals("Last flip -1.2K", TileText.flipLine(-1200));
    }

    @Test
    public void lastProfitsEmptyInput() {
        assertEquals(0, TileText.lastProfits(Collections.emptyList()).size());
        assertEquals(0, TileText.lastProfits(null).size());
    }

    @Test
    public void columnsFollowGroupsAndSwitches() {
        List<LiveGraphGroups.Section> sections = LiveGraphGroups.build(Arrays.asList(2, 3), Arrays.asList(4),
                1, Arrays.asList(5, 3));
        LiveGraphSettings st = new LiveGraphSettings();
        Map<LiveGraphSettings.Column, List<Integer>> cols = CardColumns.assign(sections, st);
        assertEquals(Arrays.asList(4), cols.get(LiveGraphSettings.Column.ON_GE));
        assertEquals(Arrays.asList(2, 3), cols.get(LiveGraphSettings.Column.PINNED));
        assertEquals(Arrays.asList(1, 5), cols.get(LiveGraphSettings.Column.WATCHING));
        st.setShowSuggestion(false);
        st.setShowRecentlyFlipped(false);
        cols = CardColumns.assign(sections, st);
        assertEquals(0, cols.get(LiveGraphSettings.Column.WATCHING).size());
    }
}
