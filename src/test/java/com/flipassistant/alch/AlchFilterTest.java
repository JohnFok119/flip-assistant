package com.flipassistant.alch;

import com.flipassistant.alch.AlchFilter.Options;
import com.flipassistant.alch.AlchFilter.Scope;
import com.flipassistant.ui.livegraphs.LiveGraphSettings;
import com.google.gson.Gson;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AlchFilterTest {

    private final List<AlchFinder.Row> pool = DemoAlchData.searchRows();

    private static List<String> names(List<AlchFinder.Row> rows) {
        List<String> out = new ArrayList<>();
        for (AlchFinder.Row r : rows) {
            out.add(r.name);
        }
        return out;
    }

    @Test
    public void defaultsListEveryProfitableFreshItemWithNoTopTwentyCut() {
        List<AlchFinder.Row> rows = AlchFilter.apply(pool, Options.defaults(false));
        assertTrue("more than the old top 20", rows.size() > AlchFinder.TOP);
        for (AlchFinder.Row r : rows) {
            assertTrue(r.profitPerCast >= 1 && r.hourlyVolume >= 1 && AlchFinder.isFresh(r));
        }
        assertFalse(names(rows).contains("Rune arrow"));     // a loss
        assertFalse(names(rows).contains("Gilded platebody")); // a stale price
    }

    @Test
    public void scopeSplitsF2pAndMembers() {
        List<AlchFinder.Row> f2p = AlchFilter.apply(pool, Options.defaults(true));
        List<AlchFinder.Row> members = AlchFilter.apply(pool, Options.defaults(false).withScope(Scope.MEMBERS));
        List<AlchFinder.Row> all = AlchFilter.apply(pool, Options.defaults(false));
        for (AlchFinder.Row r : f2p) {
            assertFalse(r.members);
        }
        for (AlchFinder.Row r : members) {
            assertTrue(r.members);
        }
        assertFalse(f2p.isEmpty());
        assertFalse(members.isEmpty());
        assertEquals(all.size(), f2p.size() + members.size());
    }

    @Test
    public void aNegativeMinProfitAlsoListsBreakEvenAndLossItems() {
        List<AlchFinder.Row> rows = AlchFilter.apply(pool, Options.defaults(false).withMinProfit(-5_000));
        assertTrue(names(rows).contains("Rune arrow"));
        assertTrue(names(rows).contains("Rune axe"));
        assertTrue(rows.size() > AlchFilter.apply(pool, Options.defaults(false)).size());
    }

    @Test
    public void minProfitAndMinVolumeCutTheList() {
        for (AlchFinder.Row r : AlchFilter.apply(pool, Options.defaults(false).withMinProfit(1_500))) {
            assertTrue(r.profitPerCast >= 1_500);
        }
        for (AlchFinder.Row r : AlchFilter.apply(pool, Options.defaults(false).withMinVolume(1_000))) {
            assertTrue(r.hourlyVolume >= 1_000);
        }
    }

    @Test
    public void staleToggleAddsRowsWithOldPrices() {
        List<AlchFinder.Row> fresh = AlchFilter.apply(pool, Options.defaults(false));
        List<AlchFinder.Row> withStale = AlchFilter.apply(pool, Options.defaults(false).withShowStale(true));
        assertTrue(withStale.size() > fresh.size());
        assertTrue(names(withStale).contains("Gilded platebody"));
    }

    @Test
    public void findAllBuildsTheWholePoolWithPriceAges() {
        com.flipassistant.prices.PriceStore store = new com.flipassistant.prices.PriceStore();
        long now = 1_700_000_000L;
        java.util.Map<Integer, com.flipassistant.prices.PriceStore.ItemMapping> maps = new java.util.HashMap<>();
        java.util.Map<Integer, com.flipassistant.prices.PriceStore.Latest> latest = new java.util.HashMap<>();
        java.util.Map<Integer, com.flipassistant.prices.PriceStore.Bucket> hour = new java.util.HashMap<>();
        latest.put(AlchTracker.NATURE_RUNE_ID, new com.flipassistant.prices.PriceStore.Latest(105, now - 30, 100, now - 30));
        int n = 60;
        for (int i = 1; i <= n; i++) { // 60 profitable items: more than the old cap, half of them with an old price
            maps.put(i, new com.flipassistant.prices.PriceStore.ItemMapping(i, "Item " + i, i % 2 == 0, 10, 2_000, 2_000, 1_000, "x"));
            long age = i <= 30 ? 60 : 7_200;
            latest.put(i, new com.flipassistant.prices.PriceStore.Latest(1_000, now - age, 900, now - age));
            hour.put(i, new com.flipassistant.prices.PriceStore.Bucket(now - 1800, 1_000, 10, 900, 25));
        }
        store.putMapping(maps);
        store.putLatest(latest);
        store.putOneHour(hour);
        List<AlchFinder.Row> all = AlchFinder.findAll(store, false, now);
        assertEquals(n, all.size());
        assertEquals(30, AlchFilter.apply(all, Options.defaults(false)).size());
        assertEquals(n, AlchFilter.apply(all, Options.defaults(false).withShowStale(true).withMinVolume(0)).size());
    }

    @Test
    public void theFiltersAreSavedAndReadBackPerAccountSettings() {
        Gson gson = new Gson();
        LiveGraphSettings s = new LiveGraphSettings();
        assertNull(s.getAlchScope());
        s.setAlchScope(Scope.MEMBERS);
        s.setAlchMinProfit(-25);
        s.setAlchMinVolume(40);
        s.setAlchShowStale(true);
        LiveGraphSettings back = LiveGraphSettings.decode(gson, s.encode(gson));
        assertEquals(Scope.MEMBERS, back.getAlchScope());
        assertEquals(-25, back.getAlchMinProfit());
        assertEquals(40, back.getAlchMinVolume());
        assertTrue(back.isAlchShowStale());
        LiveGraphSettings old = LiveGraphSettings.decode(gson, "{\"view\":\"ALCH\"}"); // an older file
        assertNull(old.getAlchScope());
        assertEquals(1, old.getAlchMinProfit());
        assertEquals(1, old.getAlchMinVolume());
        assertFalse(old.isAlchShowStale());
    }
}
