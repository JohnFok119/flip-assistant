package com.flipassistant.local;

import com.flipassistant.engine.ItemMarket;
import com.flipassistant.engine.Market;
import com.flipassistant.prices.PriceStore;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Guide prices are looked up only for the items the guards read, never for the whole market. */
public class GuidePriceAttachTest {

    private static Market market(int... ids) {
        List<ItemMarket> items = new ArrayList<>();
        for (int id : ids) {
            items.add(ItemMarket.builder(id).latestHigh(1100L, 5).latestLow(1000L, 5).build());
        }
        return new Market(100L, items);
    }

    @Test
    public void onlyWantedAndReadyItemsGetAGuidePriceAndOnlyTheyAreLookedUp() {
        Market m = market(1, 2, 3, 4, 5);
        List<Integer> asked = new ArrayList<>();
        Set<Integer> ids = new HashSet<>(List.of(2, 4, 99)); // 99 is not in the market
        Market out = EngineAdapter.withGuidePrices(m, ids, id -> {
            asked.add(id);
            return id * 10L;
        });
        assertEquals(Long.valueOf(20), out.get(2).guidePrice);
        assertEquals(Long.valueOf(40), out.get(4).guidePrice);
        assertNull(out.get(1).guidePrice);
        assertNull(out.get(3).guidePrice);
        assertNull(out.get(5).guidePrice);
        Collections.sort(asked);
        assertEquals(List.of(2, 4), asked);
        // the copy keeps everything else, and the original market is untouched
        assertEquals(Long.valueOf(1100), out.get(2).latestHigh);
        assertNull(m.get(2).guidePrice);
        assertEquals(5, out.items().size());
    }

    @Test
    public void withGuardsOffTheMarketCarriesNoGuidePricesAndNoLookupIsMade() {
        PriceStore store = new PriceStore();
        Map<Integer, PriceStore.ItemMapping> mappings = new HashMap<>();
        Map<Integer, PriceStore.Latest> latest = new HashMap<>();
        for (int id = 1; id <= 3; id++) {
            mappings.put(id, new PriceStore.ItemMapping(id, "i" + id, true, 10, 0, 0, 0, ""));
            latest.put(id, new PriceStore.Latest(1100, 5L, 1000, 5L));
        }
        store.putMapping(mappings);
        store.putLatest(latest);
        // the guards-off path passes no lookup at all, and never calls withGuidePrices
        Market m = EngineAdapter.buildMarket(store, 100L, Collections.emptyMap(), null);
        assertEquals(3, m.items().size());
        for (ItemMarket i : m.items()) {
            assertTrue(i.guidePrice == null);
        }
    }
}
