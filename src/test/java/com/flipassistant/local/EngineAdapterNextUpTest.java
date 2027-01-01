package com.flipassistant.local;

import com.flipassistant.engine.EngineOverloads;
import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Candidate;
import com.flipassistant.engine.Holding;
import com.flipassistant.engine.Horizon;
import com.flipassistant.engine.Likely;
import com.flipassistant.engine.Market;
import com.flipassistant.engine.ReasonCode;
import com.flipassistant.engine.Settings;
import com.flipassistant.engine.SettingsOf;
import com.flipassistant.engine.Slot;
import com.flipassistant.engine.SuggestionEngine;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionType;
import com.flipassistant.prices.PriceStore;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The side panel's data: the Next up rows and the horizon, confidence and sell target on the UI suggestion. */
public class EngineAdapterNextUpTest {

    private static final long NOW = 1_000_000L;

    private PriceStore store;
    private Market market;
    private Account account;
    private Settings settings;

    @Before
    public void setUp() {
        store = new PriceStore();
        Map<Integer, PriceStore.ItemMapping> mapping = new HashMap<>();
        Map<Integer, PriceStore.Latest> latest = new HashMap<>();
        Map<Integer, PriceStore.Bucket> hour = new HashMap<>();
        // five liquid items; a wider spread ranks higher
        for (int i = 1; i <= 5; i++) {
            int item = 1000 + i;
            if (i != 5) { // item 1005 has no mapping name
                mapping.put(item, new PriceStore.ItemMapping(item, "Item name " + i, true, 1000, 0, 0, 0, "x.png"));
            } else {
                mapping.put(item, new PriceStore.ItemMapping(item, null, true, 1000, 0, 0, 0, "x.png"));
            }
            int low = 1000;
            int high = 1000 + 100 * i;
            latest.put(item, new PriceStore.Latest(high, NOW - 60, low, NOW - 60));
            hour.put(item, new PriceStore.Bucket(NOW - 3600, high, 1000, low, 1000));
        }
        store.putMapping(mapping);
        store.putLatest(latest);
        store.putOneHour(hour);
        market = EngineAdapter.buildMarket(store, NOW);
        account = new Account(10_000_000L, List.of(Slot.empty(), Slot.empty(), Slot.empty(), Slot.empty()),
                Collections.<Holding>emptyList(), Collections.<Integer, BuyLimitUsage>emptyMap(), 1, 8);
        settings = SettingsOf.of(com.flipassistant.engine.RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false,
                Collections.<Integer>emptySet());
    }

    private List<NextUpEntry> nextUp(com.flipassistant.engine.Suggestion current, int n) {
        return EngineAdapter.nextUpEntries(SuggestionEngine.topCandidates(market, account, settings, n + 1),
                current, settings.horizon, store, n);
    }

    @Test
    public void nextUpIsTheRankedCandidatesAfterTheCurrentBuy() {
        com.flipassistant.engine.Suggestion current = EngineOverloads.suggest(market, account, settings);
        assertEquals(com.flipassistant.engine.SuggestionType.BUY, current.type);
        List<Candidate> ranked = SuggestionEngine.rankCandidates(market, account, settings);

        List<NextUpEntry> rows = nextUp(current, 3);

        assertEquals(3, rows.size());
        assertEquals(ranked.get(0).itemId, current.itemId);
        for (int i = 0; i < 3; i++) {
            assertEquals("row " + i + " is rank " + (i + 1), ranked.get(i + 1).itemId, rows.get(i).itemId);
        }
        for (NextUpEntry row : rows) {
            assertTrue(row.itemId != current.itemId);
        }
    }

    @Test
    public void rowsCarryTheCandidatesNumbers() {
        com.flipassistant.engine.Suggestion current = EngineOverloads.suggest(market, account, settings);
        Candidate second = SuggestionEngine.rankCandidates(market, account, settings).get(1);

        NextUpEntry row = nextUp(current, 3).get(0);

        assertEquals(second.quantity, row.quantity);
        assertEquals(second.buyPrice, row.buyPrice);
        assertEquals(Likely.profit(second.netMargin * second.quantity), row.expectedProfit);
        assertEquals(Likely.hours(second.cycleHours, Horizon.QUICK), row.cycleHours, 1e-12);
        assertEquals(second.confidence, row.confidence, 1e-12);
        assertEquals(Horizon.QUICK, row.horizon);
    }

    @Test
    public void anItemWithoutANameGetsAPlaceholder() {
        List<Candidate> all = SuggestionEngine.rankCandidates(market, account, settings);
        List<NextUpEntry> rows = EngineAdapter.nextUpEntries(all, null, Horizon.QUICK, store, 10);
        boolean found = false;
        for (NextUpEntry r : rows) {
            if (r.itemId == 1005) {
                assertEquals("Item 1005", r.name);
                found = true;
            } else {
                assertTrue(r.name.startsWith("Item name"));
            }
        }
        assertTrue(found);
    }

    @Test
    public void whenNoSuggestionHasAnItemNothingIsSkipped() {
        com.flipassistant.engine.Suggestion wait = new com.flipassistant.engine.Suggestion(
                com.flipassistant.engine.SuggestionType.WAIT, 0, 0, 0, Horizon.QUICK, 0, 0, 0, ReasonCode.NOTHING_TO_DO);
        List<Candidate> ranked = SuggestionEngine.rankCandidates(market, account, settings);
        List<NextUpEntry> rows = nextUp(wait, 3);
        assertEquals(3, rows.size());
        assertEquals(ranked.get(0).itemId, rows.get(0).itemId);
    }

    @Test
    public void fewerCandidatesThanRequestedGivesFewerRows() {
        Settings blockAllButTwo = SettingsOf.of(com.flipassistant.engine.RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false,
                new java.util.HashSet<>(java.util.Arrays.asList(1003, 1004, 1005)));
        com.flipassistant.engine.Suggestion current = EngineOverloads.suggest(market, account, blockAllButTwo);
        List<NextUpEntry> rows = EngineAdapter.nextUpEntries(
                SuggestionEngine.topCandidates(market, account, blockAllButTwo, 4), current, Horizon.QUICK, store, 3);
        assertEquals(1, rows.size());
    }

    @Test(expected = UnsupportedOperationException.class)
    public void theRowsAreReadOnly() {
        nextUp(null, 3).clear();
    }

    // ---------------------------------------------------------------- chips and sell target on the UI suggestion

    @Test
    public void aBuyCarriesHorizonConfidenceAndTheEnginesSellPrice() {
        com.flipassistant.engine.Suggestion s = EngineOverloads.suggest(market, account, settings);
        Candidate top = SuggestionEngine.rankCandidates(market, account, settings).get(0);

        Suggestion out = EngineAdapterOverloads.toModelSuggestion(s, account.slots, store, 7, NOW);

        assertEquals(SuggestionType.BUY, out.getType());
        assertEquals(Horizon.QUICK, out.getHorizon());
        assertEquals(s.confidence, out.getConfidence(), 1e-12);
        assertEquals(top.sellPrice, out.getTargetSellPrice());
        assertTrue(out.getTargetSellPrice() > out.getPrice());
    }

    @Test
    public void aSellsTargetIsItsOwnPrice() {
        com.flipassistant.engine.Suggestion s = new com.flipassistant.engine.Suggestion(
                com.flipassistant.engine.SuggestionType.SELL, 1003, 1250, 10, Horizon.SWING, 900, 0.5, 0.7,
                ReasonCode.SELL_HELD);
        Suggestion out = EngineAdapterOverloads.toModelSuggestion(s, account.slots, store, 8, NOW);
        assertEquals(SuggestionType.SELL, out.getType());
        assertEquals(Horizon.SWING, out.getHorizon());
        assertEquals(0.7, out.getConfidence(), 1e-12);
        assertEquals(1250, out.getTargetSellPrice());
    }

    @Test
    public void aWaitHasNoChips() {
        com.flipassistant.engine.Suggestion wait = new com.flipassistant.engine.Suggestion(
                com.flipassistant.engine.SuggestionType.WAIT, 0, 0, 0, Horizon.QUICK, 0, 0, 0, ReasonCode.NOTHING_TO_DO);
        Suggestion out = EngineAdapterOverloads.toModelSuggestion(wait, account.slots, store, 9, NOW);
        assertNull(out.getHorizon());
        assertNull(out.getConfidence());
        assertEquals(0, out.getTargetSellPrice());
    }
}
