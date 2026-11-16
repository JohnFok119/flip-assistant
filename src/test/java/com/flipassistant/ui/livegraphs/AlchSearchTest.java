package com.flipassistant.ui.livegraphs;

import com.flipassistant.alch.AlchFinder;
import com.flipassistant.alch.DemoAlchData;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class AlchSearchTest {

    private final List<AlchFinder.Row> top = DemoAlchData.rows();
    private final List<AlchFinder.Row> pool = DemoAlchData.searchRows();

    private static List<String> names(List<AlchFinder.Row> rows) {
        List<String> out = new ArrayList<>();
        for (AlchFinder.Row r : rows) {
            out.add(r.name);
        }
        return out;
    }

    @Test
    public void matchesNamesContainingTheText() {
        List<String> names = names(AlchSearch.filter("scimitar", pool));
        assertTrue(names.contains("Rune scimitar"));
        assertTrue(names.contains("Dragon scimitar"));
        assertEquals(2, names.size());
    }

    @Test
    public void isCaseInsensitive() {
        assertEquals(names(AlchSearch.filter("rune platebody", pool)), names(AlchSearch.filter("RUNE PlateBody", pool)));
        assertEquals(1, AlchSearch.filter("RUNE PLATEBODY", pool).size());
    }

    @Test
    public void includesItemsTheNormalListHidesAndKeepsTheirLoss() {
        assertFalse(names(top).contains("Rune arrow"));
        List<AlchFinder.Row> hits = AlchSearch.filter("rune arrow", pool);
        assertEquals(1, hits.size());
        assertTrue(hits.get(0).profitPerCast < 0);
    }

    @Test
    public void emptyQueryRestoresTheNormalView() {
        assertSame(top, AlchSearch.view("", top, pool));
        assertSame(top, AlchSearch.view("   ", top, pool));
        assertTrue(AlchSearch.filter("", pool).isEmpty());
        assertEquals(AlchSearch.filter("rune", pool), AlchSearch.view("rune", top, pool));
    }

    @Test
    public void noMatchGivesAnEmptyList() {
        assertTrue(AlchSearch.filter("zzzz", pool).isEmpty());
    }
}
