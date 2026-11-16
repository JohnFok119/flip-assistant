package com.flipassistant.alch;

import com.flipassistant.prices.PriceStore;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AlchFinderTest {

    private static final long NOW = 1_700_000_000L;
    private static final int NATURE = AlchTracker.NATURE_RUNE_ID;

    private PriceStore store;
    private final Map<Integer, PriceStore.ItemMapping> mappings = new HashMap<>();
    private final Map<Integer, PriceStore.Latest> latest = new HashMap<>();
    private final Map<Integer, PriceStore.Bucket> hour = new HashMap<>();

    @Before
    public void setUp() {
        store = new PriceStore();
        // nature rune 100 gp
        latest.put(NATURE, new PriceStore.Latest(105, NOW - 30, 100, NOW - 30));
    }

    /** Adds an item: alch value, instant-sell price (age 60 s), buy limit, members flag and last hour's low volume. */
    private void item(int id, String name, int alch, int low, Integer limit, boolean members, int volume) {
        mappings.put(id, new PriceStore.ItemMapping(id, name, members, limit, alch, alch, alch / 2, name + ".png"));
        latest.put(id, new PriceStore.Latest(low + 20, NOW - 60, low, NOW - 60));
        hour.put(id, new PriceStore.Bucket(NOW - 1800, low + 20, 10, low, volume));
    }

    private List<AlchFinder.Row> run(boolean f2pOnly) {
        store.putMapping(mappings);
        store.putLatest(latest);
        store.putOneHour(hour);
        return AlchFinder.find(store, f2pOnly, NOW);
    }

    @Test
    public void findAllKeepsLossesAndQuietItemsThatFindDrops() {
        item(1, "Rune scimitar", 960, 700, 70, true, 400);      // profit 159, in the top list
        item(2, "Rune arrow", 96, 41, null, false, 900);        // buy 42, profit 96-42-100 = -46: a loss
        item(3, "Rune dart", 600, 480, 125, false, 0);          // profit 19 but no volume: find() drops it
        store.putMapping(mappings);
        store.putLatest(latest);
        store.putOneHour(hour);

        assertEquals(1, AlchFinder.find(store, false, NOW).size());
        List<AlchFinder.Row> all = AlchFinder.findAll(store, false, NOW);
        assertEquals(3, all.size());
        assertEquals(1, all.get(0).itemId);
        assertEquals(2, all.get(2).itemId);
        assertEquals(-46, all.get(2).profitPerCast);
        assertEquals(2, AlchFinder.findAll(store, true, NOW).size()); // f2p only leaves out members
    }

    @Test
    public void profitIsAlchValueMinusBuyPriceMinusNatureRuneAndRowsAreRankedByIt() {
        item(1, "Rune scimitar", 960, 700, 70, true, 400);      // buy 701, profit 960-701-100 = 159
        item(2, "Yew longbow", 1_920, 1_500, 125, false, 900);  // buy 1,501, profit 319
        item(3, "Mithril axe", 600, 480, 125, false, 50);       // buy 481, profit 19
        List<AlchFinder.Row> rows = run(false);

        assertEquals(3, rows.size());
        assertEquals(2, rows.get(0).itemId);
        assertEquals(1_501, rows.get(0).buyPrice);
        assertEquals(319, rows.get(0).profitPerCast);
        assertEquals(Integer.valueOf(125), rows.get(0).limit);
        assertEquals(Long.valueOf(125 * 319L), rows.get(0).maxPer4h);
        assertEquals(900, rows.get(0).hourlyVolume);
        assertEquals(1, rows.get(1).itemId);
        assertEquals(3, rows.get(2).itemId);
    }

    @Test
    public void itemsThatLoseOrBreakEvenAreLeftOut() {
        item(1, "Break even", 801, 700, 10, false, 100); // 801 - 701 - 100 = 0
        item(2, "Loss", 700, 700, 10, false, 100);
        assertTrue(run(false).isEmpty());
    }

    @Test
    public void lowVolumeStalePricesAndMissingDataAreLeftOut() {
        item(1, "No trades", 960, 700, 70, false, 0);   // under 1 unit an hour
        item(2, "Thin but ok", 960, 700, 70, false, 1); // exactly 1 unit an hour stays
        item(3, "Old price", 960, 700, 70, false, 100);
        latest.put(3, new PriceStore.Latest(720, NOW - 7_200, 700, NOW - 7_200)); // 2 hours old
        item(4, "No price", 960, 700, 70, false, 100);
        latest.put(4, new PriceStore.Latest(720, NOW - 60, null, null));
        item(5, "No alch value", 0, 700, 70, false, 100);
        item(6, "No hourly bucket", 960, 700, 70, false, 100);
        hour.remove(6);

        List<AlchFinder.Row> rows = run(false);
        assertEquals(1, rows.size());
        assertEquals(2, rows.get(0).itemId);
    }

    @Test
    public void membersItemsAreLeftOutInFreeToPlayMode() {
        item(1, "Members item", 1_920, 1_500, 100, true, 100);
        item(2, "F2P item", 960, 700, 100, false, 100);
        assertEquals(2, run(false).size());
        List<AlchFinder.Row> f2p = run(true);
        assertEquals(1, f2p.size());
        assertEquals(2, f2p.get(0).itemId);
    }

    @Test
    public void anUnknownLimitStaysWithUnknownMaxPer4h() {
        item(1, "No limit listed", 1_920, 1_500, null, false, 100);
        List<AlchFinder.Row> rows = run(false);
        assertEquals(1, rows.size());
        assertNull(rows.get(0).limit);
        assertNull(rows.get(0).maxPer4h);
    }

    @Test
    public void onlyTheTwentyBestAreReturned() {
        for (int i = 1; i <= 30; i++) {
            item(i, "Item " + i, 1_000 + i * 10, 700, 100, false, 100); // profit 199 + 10 i
        }
        List<AlchFinder.Row> rows = run(false);
        assertEquals(AlchFinder.TOP, rows.size());
        assertEquals(30, rows.get(0).itemId);
        assertEquals(11, rows.get(19).itemId);
    }

    @Test
    public void withoutANatureRunePriceThereIsNothingToRank() {
        item(1, "Rune scimitar", 960, 700, 70, false, 100);
        latest.remove(NATURE);
        assertTrue(run(false).isEmpty());
    }
}
