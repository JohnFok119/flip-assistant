package com.flipassistant.ui.livegraphs;

import com.google.gson.Gson;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PinnedGraphsTest {

    /** The store of the tests: a map in memory. */
    private static final class MemoryStore implements PinnedGraphs.Store {
        final Map<Long, List<Integer>> saved = new HashMap<>();
        final Map<Long, String> settings = new HashMap<>();

        @Override
        public String loadSettings(long accountHash) {
            return settings.get(accountHash);
        }

        @Override
        public void saveSettings(long accountHash, String text) {
            settings.put(accountHash, text);
        }

        @Override
        public List<Integer> load(long accountHash) {
            return saved.getOrDefault(accountHash, new ArrayList<>());
        }

        @Override
        public void save(long accountHash, List<Integer> itemIds) {
            saved.put(accountHash, new ArrayList<>(itemIds));
        }
    }

    @Test
    public void add_putsTheNewestPinFirstAndReAddingMovesItToTheFront() {
        PinnedGraphs pins = new PinnedGraphs(new MemoryStore(), new Gson());
        pins.add(10);
        pins.add(20);
        pins.add(30);
        assertEquals(Arrays.asList(30, 20, 10), pins.items());

        pins.add(10);
        assertEquals(Arrays.asList(10, 30, 20), pins.items());
        assertTrue(pins.contains(20));
    }

    @Test
    public void remove_dropsOnlyThatPin() {
        PinnedGraphs pins = new PinnedGraphs(new MemoryStore(), new Gson());
        pins.add(1);
        pins.add(2);
        pins.remove(1);
        pins.remove(99);

        assertEquals(Arrays.asList(2), pins.items());
        assertFalse(pins.contains(1));
    }

    @Test
    public void saveThenLoad_roundTripsInOrderPerAccount() {
        MemoryStore store = new MemoryStore();
        PinnedGraphs first = new PinnedGraphs(store, new Gson());
        first.switchAccount(111L);
        first.add(5);
        first.add(6);
        first.save();
        first.switchAccount(222L);
        first.add(9);
        first.save();

        PinnedGraphs restarted = new PinnedGraphs(store, new Gson());
        restarted.switchAccount(111L);
        assertEquals(Arrays.asList(6, 5), restarted.items());
        restarted.switchAccount(222L);
        assertEquals(Arrays.asList(9), restarted.items());
        restarted.switchAccount(null);
        assertTrue(restarted.items().isEmpty());
    }

    @Test
    public void settings_areSavedAndLoadedPerAccountAndReset() {
        MemoryStore store = new MemoryStore();
        PinnedGraphs first = new PinnedGraphs(store, new Gson());
        first.switchAccount(111L);
        first.settings().setView(LiveGraphSettings.View.LIST);
        first.save();
        first.switchAccount(222L);
        assertEquals(LiveGraphSettings.View.CARDS, first.settings().getView());

        PinnedGraphs restarted = new PinnedGraphs(store, new Gson());
        restarted.switchAccount(111L);
        assertEquals(LiveGraphSettings.View.LIST, restarted.settings().getView());
        restarted.switchAccount(null);
        assertEquals(LiveGraphSettings.View.CARDS, restarted.settings().getView());
    }

    @Test
    public void aNegativeAccountHash_isAnAccountToo_onlyMinusOneAndZeroAreNot() {
        MemoryStore store = new MemoryStore();
        PinnedGraphs first = new PinnedGraphs(store, new Gson());
        first.switchAccount(-8123456789L);
        first.add(7);
        first.save();

        PinnedGraphs restarted = new PinnedGraphs(store, new Gson());
        restarted.switchAccount(-8123456789L);
        assertEquals(Arrays.asList(7), restarted.items());

        restarted.switchAccount(-1L);
        restarted.add(8);
        restarted.save();
        assertTrue(store.saved.get(-1L) == null);
    }

    @Test
    public void fileText_roundTripsAndADamagedFileGivesNoPins() {
        Gson gson = new Gson();
        String text = PinnedGraphs.encode(gson, Arrays.asList(4, 3, 2));

        assertEquals(Arrays.asList(4, 3, 2), PinnedGraphs.decode(gson, text));
        assertTrue(PinnedGraphs.decode(gson, "{not json").isEmpty());
        assertTrue(PinnedGraphs.decode(gson, "").isEmpty());
    }

    @Test
    public void unpin_removesTheItemFromThePinnedSetAndFromTheSavedFile() {
        MemoryStore store = new MemoryStore();
        PinnedGraphs pins = new PinnedGraphs(store, new Gson());
        pins.switchAccount(111L);
        pins.add(5);
        pins.add(6);
        pins.save();
        assertEquals(Arrays.asList(6, 5), store.saved.get(111L));

        pins.remove(6);
        pins.save();

        assertFalse(pins.contains(6));
        assertEquals(Arrays.asList(5), pins.items());
        assertEquals(Arrays.asList(5), store.saved.get(111L));
        PinnedGraphs restarted = new PinnedGraphs(store, new Gson());
        restarted.switchAccount(111L);
        assertEquals(Arrays.asList(5), restarted.items());
    }

    @Test
    public void unpinningAPinnedGeItem_keepsItUnderYourOffers() {
        java.util.List<LiveGraphGroups.Section> before = LiveGraphGroups.build(
                Arrays.asList(5, 6), Arrays.asList(6), 0, new ArrayList<>());
        assertEquals(LiveGraphGroups.Group.PINNED, before.get(0).group);
        java.util.List<LiveGraphGroups.Section> after = LiveGraphGroups.build(
                Arrays.asList(5), Arrays.asList(6), 0, new ArrayList<>());
        assertEquals(LiveGraphGroups.Group.OFFERS, after.get(1).group);
        assertEquals(Arrays.asList(6), after.get(1).itemIds);
    }

    @Test
    public void watchlistNextIndex_landsOnTheItemThatTookThePlace() {
        assertEquals(1, WatchlistView.nextIndex(Arrays.asList(1, 2, 3), 2, 2));
        assertEquals(1, WatchlistView.nextIndex(Arrays.asList(1, 2, 3), 3, 2));
        assertEquals(0, WatchlistView.nextIndex(Arrays.asList(1, 2, 3), 9, 2));
    }
}
