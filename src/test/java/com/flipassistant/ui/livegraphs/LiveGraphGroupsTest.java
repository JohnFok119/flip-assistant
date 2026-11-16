package com.flipassistant.ui.livegraphs;

import com.flipassistant.model.FlipV2;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class LiveGraphGroupsTest {

    private static final long NOW = 1_700_000_000L;

    private static FlipV2 flip(int itemId, long closedSecondsAgo) {
        FlipV2 f = new FlipV2();
        f.setItemId(itemId);
        f.setClosedTime((int) (NOW - closedSecondsAgo));
        f.setOpenedTime((int) (NOW - closedSecondsAgo - 600));
        return f;
    }

    private static List<Integer> ids(Integer... ids) {
        return Arrays.asList(ids);
    }

    @Test
    public void build_putsEachItemInTheFirstGroupThatHasIt_suggestionFirst() {
        List<LiveGraphGroups.Section> sections = LiveGraphGroups.build(
                ids(1, 2), ids(2, 3, 4), 4, ids(5, 1, 3, 6));

        assertEquals(4, sections.size());
        assertEquals(LiveGraphGroups.Group.SUGGESTION, sections.get(0).group);
        assertEquals(ids(4), sections.get(0).itemIds);
        assertEquals(LiveGraphGroups.Group.PINNED, sections.get(1).group);
        assertEquals(ids(1, 2), sections.get(1).itemIds);
        assertEquals(LiveGraphGroups.Group.OFFERS, sections.get(2).group);
        assertEquals(ids(3), sections.get(2).itemIds);
        assertEquals(LiveGraphGroups.Group.RECENT, sections.get(3).group);
        assertEquals(ids(5, 6), sections.get(3).itemIds);
    }

    @Test
    public void build_aSuggestedItemThatIsAlsoPinnedAndInAnOfferShowsOnlyInTheFirstSuggestionSection() {
        List<LiveGraphGroups.Section> sections = LiveGraphGroups.build(ids(9, 8), ids(9, 7), 9, ids(9, 6));

        assertEquals(LiveGraphGroups.Group.SUGGESTION, sections.get(0).group);
        assertEquals(ids(9), sections.get(0).itemIds);
        int count = 0;
        for (LiveGraphGroups.Section section : sections) {
            count += java.util.Collections.frequency(section.itemIds, 9);
        }
        assertEquals(1, count);
        assertEquals(ids(8), sections.get(1).itemIds);
        assertEquals(ids(7), sections.get(2).itemIds);
        assertEquals(ids(6), sections.get(3).itemIds);
    }

    @Test
    public void build_showsTheSuggestionGroupFirst() {
        List<LiveGraphGroups.Section> sections = LiveGraphGroups.build(
                Collections.<Integer>emptyList(), ids(10), 20, ids(30));

        assertEquals(Arrays.asList("Suggestion", "Your offers", "Recently flipped"),
                Arrays.asList(sections.get(0).group.label, sections.get(1).group.label, sections.get(2).group.label));
        assertEquals(ids(20), sections.get(0).itemIds);
    }

    @Test
    public void build_unpinningAnAutoItemMovesItBackToItsAutoGroup() {
        List<LiveGraphGroups.Section> pinned = LiveGraphGroups.build(ids(7), ids(7), 0, ids());
        assertEquals(LiveGraphGroups.Group.PINNED, pinned.get(0).group);
        assertEquals(1, pinned.size());

        List<LiveGraphGroups.Section> unpinned = LiveGraphGroups.build(ids(), ids(7), 0, ids());
        assertEquals(1, unpinned.size());
        assertEquals(LiveGraphGroups.Group.OFFERS, unpinned.get(0).group);
        assertEquals(ids(7), unpinned.get(0).itemIds);
    }

    @Test
    public void build_noItemsAtAllGivesNoSections() {
        assertTrue(LiveGraphGroups.build(ids(), ids(), -1, ids()).isEmpty());
    }

    @Test
    public void recentItems_keepsOnlyTheLastThreeHoursNewestFirstWithoutRepeats() {
        List<FlipV2> flips = Arrays.asList(
                flip(1, 600),
                flip(2, 3 * 3600 + 60),   // older than 3 hours: out
                flip(3, 3600),
                flip(1, 7200),            // item 1 again, older: the item stays once
                flip(4, 3 * 3600 - 60));  // just inside the window

        assertEquals(ids(1, 3, 4), LiveGraphGroups.recentItems(flips, NOW));
    }

    @Test
    public void recentItems_isCappedAtEight() {
        List<FlipV2> flips = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            flips.add(flip(i, i * 60L));
        }
        List<Integer> recent = LiveGraphGroups.recentItems(flips, NOW);

        assertEquals(8, recent.size());
        assertEquals(ids(1, 2, 3, 4, 5, 6, 7, 8), recent);
    }
}
