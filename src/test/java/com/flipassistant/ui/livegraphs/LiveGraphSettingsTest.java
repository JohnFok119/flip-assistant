package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;
import com.flipassistant.ui.livegraphs.LiveGraphSettings.ChartMode;
import com.flipassistant.ui.livegraphs.LiveGraphSettings.Column;
import com.flipassistant.ui.livegraphs.LiveGraphSettings.View;
import com.google.gson.Gson;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LiveGraphSettingsTest {

    private final Gson gson = new Gson();

    @Test
    public void defaults_showAllColumnsInOrderWithEverythingOn() {
        LiveGraphSettings s = new LiveGraphSettings();
        assertEquals(View.CARDS, s.getView());
        assertEquals(ChartMode.LINE, s.getChartMode());
        assertEquals(Arrays.asList(Column.ON_GE, Column.PINNED, Column.WATCHING), s.visibleColumns());
        assertTrue(s.isVolumeBars() && s.isOfferLine() && s.isSuggestionFirst());
        assertTrue(s.isShowSuggestion() && s.isShowNextUp() && s.isShowRecentlyFlipped());
    }

    @Test
    public void move_swapsWithTheNeighbourAndStopsAtTheEnds() {
        LiveGraphSettings s = new LiveGraphSettings();
        s.move(Column.WATCHING, -1);
        assertEquals(Arrays.asList(Column.ON_GE, Column.WATCHING, Column.PINNED), s.getOrder());
        s.move(Column.ON_GE, -1);
        s.move(Column.PINNED, 1);
        assertEquals(Arrays.asList(Column.ON_GE, Column.WATCHING, Column.PINNED), s.getOrder());
    }

    @Test
    public void hiddenColumns_areLeftOutOfVisibleColumns() {
        LiveGraphSettings s = new LiveGraphSettings();
        s.setShown(Column.PINNED, false);
        assertEquals(Arrays.asList(Column.ON_GE, Column.WATCHING), s.visibleColumns());
        assertFalse(s.isShown(Column.PINNED));
        s.setShown(Column.PINNED, true);
        assertEquals(3, s.visibleColumns().size());
    }

    @Test
    public void view_alchRoundTripsAndOldTextStillDecodes() {
        LiveGraphSettings s = new LiveGraphSettings();
        s.setView(View.ALCH);
        assertEquals(View.ALCH, LiveGraphSettings.decode(gson, s.encode(gson)).getView());
        assertEquals("High alch", View.ALCH.label);
        assertEquals(View.LIST, LiveGraphSettings.decode(gson, "{\"view\":\"LIST\"}").getView());
        assertEquals(View.WATCHLIST, LiveGraphSettings.decode(gson, "{\"view\":\"WATCHLIST\"}").getView());
        assertEquals(View.CARDS, LiveGraphSettings.decode(gson, "{\"view\":\"SOMETHING_NEW\"}").getView());
    }

    @Test
    public void encodeDecode_roundTripsEverySetting() {
        LiveGraphSettings s = new LiveGraphSettings();
        s.setView(View.WATCHLIST);
        s.setChartMode(ChartMode.CANDLES);
        s.setRange(Range.DAYS_7);
        s.setCompact(true);
        s.move(Column.WATCHING, -1);
        s.setShown(Column.ON_GE, false);
        s.setShowNextUp(false);
        s.setVolumeBars(false);
        s.setOfferLine(false);
        s.setSuggestionFirst(false);
        LiveGraphSettings back = LiveGraphSettings.decode(gson, s.encode(gson));
        assertEquals(View.WATCHLIST, back.getView());
        assertEquals(ChartMode.CANDLES, back.getChartMode());
        assertEquals(Range.DAYS_7, back.getRange());
        assertTrue(back.isCompact());
        assertEquals(s.getOrder(), back.getOrder());
        assertEquals(Arrays.asList(Column.WATCHING, Column.PINNED), back.visibleColumns());
        assertFalse(back.isShowNextUp());
        assertTrue(back.isShowSuggestion());
        assertFalse(back.isVolumeBars());
        assertFalse(back.isOfferLine());
        assertFalse(back.isSuggestionFirst());
    }

    @Test
    public void decode_fallsBackToDefaultsForEmptyDamagedOrUnknownValues() {
        assertEquals(View.CARDS, LiveGraphSettings.decode(gson, null).getView());
        assertEquals(View.CARDS, LiveGraphSettings.decode(gson, "  ").getView());
        assertEquals(View.CARDS, LiveGraphSettings.decode(gson, "{not json").getView());
        LiveGraphSettings s = LiveGraphSettings.decode(gson,
                "{\"view\":\"NOPE\",\"range\":\"DAYS_7\",\"order\":[\"WATCHING\",\"X\"]}");
        assertEquals(View.CARDS, s.getView());
        assertEquals(Range.DAYS_7, s.getRange());
        assertEquals(Arrays.asList(Column.WATCHING, Column.ON_GE, Column.PINNED), s.getOrder());
    }
}
