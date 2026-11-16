package com.flipassistant.ui.livegraphs;

import com.flipassistant.model.ItemIdName;
import com.flipassistant.ui.FuzzySearchScorer;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ItemSearchTest {

    private static final List<ItemIdName> ITEMS = Arrays.asList(
            new ItemIdName(960, "Plank"),
            new ItemIdName(8778, "Oak plank"),
            new ItemIdName(8780, "Teak plank"),
            new ItemIdName(25629, "Plank sack"),
            new ItemIdName(1515, "Yew logs"),
            new ItemIdName(1514, "Magic logs"),
            new ItemIdName(855, "Yew longbow"),
            new ItemIdName(857, "Yew shortbow"),
            new ItemIdName(5315, "Yew seed"),
            new ItemIdName(1511, "Logs"));

    private static ItemIdName top(String query) {
        List<ItemIdName> found = ItemSearch.rank(query, ITEMS, 8, new FuzzySearchScorer());
        assertTrue("no result for " + query, !found.isEmpty());
        return found.get(0);
    }

    @Test
    public void rank_plankFindsThePlankItself_thenTheOtherPlanks() {
        assertEquals("Plank", top("plank").getName());
        List<ItemIdName> found = ItemSearch.rank("plank", ITEMS, 8, new FuzzySearchScorer());
        assertEquals(Arrays.asList("Plank", "Plank sack", "Oak plank", "Teak plank"),
                Arrays.asList(found.get(0).getName(), found.get(1).getName(), found.get(2).getName(), found.get(3).getName()));
    }

    @Test
    public void rank_yewFindsYewLogsFirstAndOnlyYewItemsBeforeOthers() {
        assertEquals("Yew logs", top("yew").getName());
        List<ItemIdName> found = ItemSearch.rank("YEW", ITEMS, 3, new FuzzySearchScorer());
        assertEquals(3, found.size());
        for (ItemIdName item : found) {
            assertTrue(item.getName().startsWith("Yew"));
        }
    }

    @Test
    public void rank_anEmptyQueryFindsNothing() {
        assertTrue(ItemSearch.rank("  ", ITEMS, 8, new FuzzySearchScorer()).isEmpty());
    }
}
