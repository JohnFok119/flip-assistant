package com.flipassistant.ui.livegraphs;

import com.flipassistant.model.FlipV2;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OfferRowsTest {

    private static String name(int id) {
        return id == 4151 ? "Abyssal whip" : null;
    }

    @Test
    public void cancelledLinesAreParsedNewestFirstAndDamagedOnesSkipped() {
        List<String> lines = Arrays.asList(
                "{\"v\":1,\"ev\":\"cancelled\",\"ts\":1000,\"slot\":1,\"itemId\":4151,\"side\":\"buy\",\"filled\":5}",
                "{\"v\":1,\"ev\":\"fill\",\"ts\":1100,\"itemId\":4151,\"side\":\"buy\"}",
                "not json {",
                "{\"v\":1,\"ev\":\"cancelled\",\"ts\":2000,\"slot\":2,\"itemId\":99,\"side\":\"sell\"}",
                "{\"v\":1,\"ev\":\"cancelled\",\"ts\":3000,\"itemId\":99,\"side\":\"other\"}");
        List<OfferRows.Cancelled> rows = OfferRows.cancelled(lines, OfferRowsTest::name);
        assertEquals(2, rows.size());
        assertEquals(2000, rows.get(0).time);
        assertEquals("Item 99", rows.get(0).name);
        assertFalse(rows.get(0).buy);
        assertEquals(-1, rows.get(0).filled);
        assertEquals("Abyssal whip", rows.get(1).name);
        assertTrue(rows.get(1).buy);
        assertEquals(5, rows.get(1).filled);
    }

    @Test
    public void noLinesGiveNoRows() {
        assertTrue(OfferRows.cancelled(null, OfferRowsTest::name).isEmpty());
        assertTrue(OfferRows.cancelled(Collections.emptyList(), OfferRowsTest::name).isEmpty());
        assertTrue(OfferRows.active(null, null).isEmpty());
        assertTrue(OfferRows.completed(null, OfferRowsTest::name).isEmpty());
    }

    @Test
    public void completedKeepsClosedQuantityAndSortsNewestFirst() {
        FlipV2 older = new FlipV2();
        older.setItemId(4151);
        older.setClosedQuantity(10);
        older.setClosedTime(500);
        older.setUpdatedTime(500);
        FlipV2 newer = new FlipV2();
        newer.setItemId(99);
        newer.setClosedQuantity(2);
        newer.setClosedTime(900);
        newer.setUpdatedTime(900);
        FlipV2 open = new FlipV2();
        open.setItemId(5);
        List<FlipV2> flips = new ArrayList<>(Arrays.asList(older, open, newer));
        List<OfferRows.Done> rows = OfferRows.completed(flips, OfferRowsTest::name);
        assertEquals(2, rows.size());
        assertEquals(99, rows.get(0).itemId);
        assertEquals("Abyssal whip", rows.get(1).name);
    }

    @Test
    public void arrowKeysStepAndStopAtTheEnds() {
        List<Integer> order = Arrays.asList(10, 20, 30);
        assertEquals(20, WatchlistView.step(order, 10, 1));
        assertEquals(30, WatchlistView.step(order, 30, 1));
        assertEquals(10, WatchlistView.step(order, 10, -1));
        assertEquals(10, WatchlistView.step(order, 77, 1));
        assertEquals(-1, WatchlistView.step(Collections.emptyList(), 10, 1));
    }
}
