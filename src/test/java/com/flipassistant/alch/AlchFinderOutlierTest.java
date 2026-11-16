package com.flipassistant.alch;

import com.flipassistant.prices.PriceStore;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** The buy price must not trust a lone dumped unit: the Maple shield case from the live data. */
public class AlchFinderOutlierTest {

    private static final long NOW = 1_700_000_000L;
    private static final int NATURE = AlchTracker.NATURE_RUNE_ID;
    private static final int MAPLE_SHIELD = 22257;

    private final PriceStore store = new PriceStore();

    @Before
    public void setUp() {
        Map<Integer, PriceStore.Latest> latest = new HashMap<>();
        latest.put(NATURE, new PriceStore.Latest(105, NOW - 30, 100, NOW - 30)); // nature rune 100 gp
        store.putLatest(latest);
    }

    /** Maple shield: alch 192, latest low {@code latestLow}, 1h average high 75 / low 76, and no 5m prints on the high side. */
    private void mapleShield(int latestLow) {
        Map<Integer, PriceStore.ItemMapping> mapping = new HashMap<>();
        mapping.put(MAPLE_SHIELD, new PriceStore.ItemMapping(MAPLE_SHIELD, "Maple shield", true, 70, 192, 192, 96, "x.png"));
        mapping.put(NATURE, new PriceStore.ItemMapping(NATURE, "Nature rune", false, 18000, 0, 0, 0, "n.png"));
        store.putMapping(mapping);
        Map<Integer, PriceStore.Latest> latest = new HashMap<>();
        latest.put(NATURE, new PriceStore.Latest(105, NOW - 30, 100, NOW - 30));
        latest.put(MAPLE_SHIELD, new PriceStore.Latest(80, NOW - 60, latestLow, NOW - 60));
        store.putLatest(latest);
        store.putFiveMinute(Collections.singletonMap(MAPLE_SHIELD, new PriceStore.Bucket(NOW - 300, null, 0, 15, 3)));
        store.putOneHour(Collections.singletonMap(MAPLE_SHIELD, new PriceStore.Bucket(NOW - 1800, 75, 40, 76, 30)));
    }

    private static AlchFinder.Row row(List<AlchFinder.Row> rows) {
        for (AlchFinder.Row r : rows) {
            if (r.itemId == MAPLE_SHIELD) {
                return r;
            }
        }
        return null;
    }

    @Test
    public void mapleShieldDoesNotBuyAt16WithAHugeProfit() {
        mapleShield(15);
        AlchFinder.Row r = row(AlchFinder.find(store, false, NOW));
        assertNotNull(r);
        assertEquals(77, r.buyPrice);             // 1h average low 76 + 1 gp, not 15 + 1
        assertEquals(192 - 77 - 100, r.profitPerCast);
        assertTrue(r.profitPerCast < 192 - 16 - 100);
    }

    @Test
    public void theWholeListUsesTheSameTrustedPrice() {
        mapleShield(15);
        AlchFinder.Row r = row(AlchFinder.findAll(store, false, NOW));
        assertNotNull(r);
        assertEquals(77, r.buyPrice);
    }

    @Test
    public void aLowNearTheHourlyAverageIsKept() {
        mapleShield(70); // 70 >= 0.7 x 76, so a normal dip: trust the latest low
        assertEquals(71, row(AlchFinder.find(store, false, NOW)).buyPrice);
    }

    @Test
    public void withNoHourlyAverageTheLatestLowIsKept() {
        mapleShield(15);
        store.putOneHour(Collections.singletonMap(MAPLE_SHIELD, new PriceStore.Bucket(NOW - 1800, null, 0, null, 30)));
        assertEquals(16, row(AlchFinder.find(store, false, NOW)).buyPrice);
    }
}
