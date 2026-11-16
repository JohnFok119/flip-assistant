package com.flipassistant.ui.livegraphs;

import com.flipassistant.alch.AlchFilter;
import com.flipassistant.alch.AlchFinder;
import com.flipassistant.alch.DemoAlchData;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class AlchSectionExpandTest {

    private final List<Integer> told = new ArrayList<>();
    private final AlchSection section = new AlchSection(id -> null, id -> { }, () -> { }, id -> new TileModel(),
            told::add, null, o -> { });
    private final List<AlchFinder.Row> pool = DemoAlchData.searchRows();

    private int idAt(int viewRow) {
        // the table lists the default filter's rows, best profit per cast first (the pool is already in that order)
        return AlchFilter.apply(pool, AlchFilter.Options.defaults(false)).get(viewRow).itemId;
    }

    @Test
    public void clickingARowTogglesItsCardAndOneRowIsOpenAtATime() {
        section.setPool(pool);
        assertEquals(-1, section.expandedItem());

        section.clickRow(0);
        assertEquals(idAt(0), section.expandedItem());

        section.clickRow(0); // the same row again closes it
        assertEquals(-1, section.expandedItem());

        section.clickRow(0);
        section.clickRow(2); // another row moves the card there
        assertEquals(idAt(2), section.expandedItem());
        assertEquals(idAt(2), (int) told.get(told.size() - 1));
    }

    @Test
    public void theOpenRowSurvivesARefreshAndASearchThatStillListsIt() {
        section.setPool(pool);
        section.open(1127); // Rune platebody
        int open = section.expandedItem();

        section.setPool(pool); // the 20 second refresh
        assertEquals(open, section.expandedItem());

        section.setQuery("rune");
        assertEquals(open, section.expandedItem());
    }

    @Test
    public void theCardClosesWhenASearchNoLongerListsTheItem() {
        section.setPool(pool);
        section.open(1127);
        assertEquals(1127, section.expandedItem());
        section.setQuery("dragon");
        assertEquals(-1, section.expandedItem());
        assertEquals(-1, (int) told.get(told.size() - 1));
    }
}
