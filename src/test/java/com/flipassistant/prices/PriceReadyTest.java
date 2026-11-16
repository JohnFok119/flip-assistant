package com.flipassistant.prices;

import com.flipassistant.local.EngineAdapter;
import com.flipassistant.model.AccountStatus;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionType;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** No suggestion is worked out until /mapping, /latest and /1h have each loaded once. */
public class PriceReadyTest {

    private static final long NOW = 1_000_000L;
    private static final int WHIP = 4151;

    private PriceStore store;

    @Before
    public void setUp() {
        store = new PriceStore();
    }

    private static Map<Integer, PriceStore.ItemMapping> mapping() {
        Map<Integer, PriceStore.ItemMapping> m = new HashMap<>();
        m.put(WHIP, new PriceStore.ItemMapping(WHIP, "Abyssal whip", true, 70, 0, 0, 0, "x.png"));
        return m;
    }

    private static Map<Integer, PriceStore.Latest> latest() {
        Map<Integer, PriceStore.Latest> m = new HashMap<>();
        m.put(WHIP, new PriceStore.Latest(1_500_000, NOW - 60, 1_400_000, NOW - 90));
        return m;
    }

    private static Map<Integer, PriceStore.Bucket> bucket() {
        Map<Integer, PriceStore.Bucket> m = new HashMap<>();
        m.put(WHIP, new PriceStore.Bucket(NOW - 3600, 1_490_000, 1000, 1_410_000, 1000));
        return m;
    }

    @Test
    public void aFreshStoreIsNotReady() {
        assertFalse(store.ready());
    }

    @Test
    public void readyOnlyOnceMappingLatestAndOneHourHaveAllLoaded() {
        store.putMapping(mapping());
        assertFalse(store.ready());
        store.putLatest(latest());
        assertFalse(store.ready());
        store.putOneHour(bucket());
        assertTrue(store.ready());
    }

    @Test
    public void theOrderTheFeedsArriveInDoesNotMatter() {
        store.putOneHour(bucket());
        store.putLatest(latest());
        assertFalse(store.ready());
        store.putMapping(mapping());
        assertTrue(store.ready());
    }

    @Test
    public void theFiveMinuteFeedAloneDoesNotMakeItReady() {
        store.putMapping(mapping());
        store.putLatest(latest());
        store.putFiveMinute(bucket());
        assertFalse(store.ready());
    }

    @Test
    public void staysReadyOnceLoaded() {
        store.putMapping(mapping());
        store.putLatest(latest());
        store.putOneHour(bucket());
        store.putLatest(Collections.<Integer, PriceStore.Latest>emptyMap());
        assertTrue(store.ready());
    }

    @Test
    public void beforeItIsReadyTheEngineMakesNoBuySellModifyOrAbort() {
        // a very profitable item is known, but /1h has not loaded
        store.putMapping(mapping());
        store.putLatest(latest());
        EngineAdapter adapter = new EngineAdapter(store, null, null, null, null, null);

        Suggestion s = adapter.computeSuggestion(new AccountStatus(), 123L, NOW);

        assertEquals(SuggestionType.WAIT, s.getType());
        assertTrue(s.isLoadingPrices());
        assertEquals("Loading prices…", s.getMessage());
        assertEquals(0, s.getItemId());
        assertFalse(s.isBuySuggestion());
        assertFalse(s.isSellSuggestion());
        assertFalse(s.isModifySuggestion());
        assertFalse(s.isAbortSuggestion());
    }

    @Test
    public void anOrdinaryWaitIsNotTheLoadingPlaceholder() {
        Suggestion wait = new Suggestion();
        wait.setType(SuggestionType.WAIT);
        wait.setMessage("Nothing worth flipping right now");
        assertFalse(wait.isLoadingPrices());
    }
}
