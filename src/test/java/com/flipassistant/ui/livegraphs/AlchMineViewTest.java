package com.flipassistant.ui.livegraphs;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AlchMineViewTest {

    private static TileModel model(int id) {
        TileModel m = new TileModel();
        m.itemId = id;
        m.name = "Item " + id;
        m.low = 1_000L;
        m.high = 1_100L;
        return m;
    }

    private final Map<Integer, Long> profit = new HashMap<>();

    private AlchMineView view() {
        profit.put(1, 120L);   // on the GE, has an alch value
        profit.put(3, -40L);   // pinned, has an alch value (a loss)
        profit.put(4, 5L);     // watching, has an alch value
        // 2 and 5 have no alch value
        return new AlchMineView(id -> id == 6 ? null : model(id), profit::containsKey, profit::get);
    }

    @Test
    public void listsPinnedOnGeAndWatchingItemsWithAnAlchValueGroupByGroup() {
        AlchMineView v = view();
        v.setGroups(Arrays.asList("On your GE", "Pinned", "Watching"),
                Arrays.asList(Arrays.asList(1, 2), Collections.singletonList(3), Collections.singletonList(4)));
        assertEquals(Arrays.asList(1, 3, 4), v.shownItems());
        assertTrue(v.isVisible());
    }

    @Test
    public void itemsWithoutAnAlchValueOrWithoutACardAreLeftOut() {
        AlchMineView v = view();
        profit.put(6, 10L); // has an alch value but the window has no card for it
        v.setGroups(Arrays.asList("On your GE", "Pinned", "Watching"),
                Arrays.asList(Collections.singletonList(2), Arrays.asList(5, 6), Collections.<Integer>emptyList()));
        assertTrue(v.shownItems().isEmpty());
    }

    @Test
    public void theSectionHidesItselfWhenNothingQualifiesAndComesBack() {
        AlchMineView v = view();
        List<String> labels = Arrays.asList("Pinned");
        v.setGroups(labels, Collections.singletonList(Collections.singletonList(2)));
        assertFalse(v.isVisible());
        v.setGroups(labels, Collections.singletonList(Collections.singletonList(1)));
        assertTrue(v.isVisible());
        assertEquals(Collections.singletonList(1), v.shownItems());
    }
}
