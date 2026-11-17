package com.flipassistant.local;

import com.flipassistant.controller.Persistance;
import com.flipassistant.engine.GuardMode;
import com.flipassistant.engine.GuardModes;
import com.flipassistant.model.AccountStatus;
import com.flipassistant.model.GrandExchangeUncollectedManager;
import com.flipassistant.model.Inventory;
import com.flipassistant.model.OfferManager;
import com.flipassistant.model.RSItem;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionPreferencesManager;
import com.flipassistant.model.SuggestionType;
import com.flipassistant.prices.PriceStore;
import com.flipassistant.prices.WikiPriceClient;
import com.flipassistant.rs.AccountSuggestionPreferencesRS;
import com.flipassistant.rs.OsrsLoginRS;
import com.google.gson.Gson;
import net.runelite.api.Client;
import net.runelite.client.util.Filepath;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The price-history gate, end to end through {@link EngineAdapter#computeSuggestion}: with the default guard modes no
 * history is requested and no BUY waits for it; with G1 on SHADOW the history of the candidates is requested and the
 * engine is told to require it.
 */
public class HistoryGateTest {

    private static final long NOW = 1_000_000L;
    private static final long ACC = 77L;

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private ScheduledExecutorService executor;
    private GuardModes modes = GuardModes.defaults();
    private final List<String> timeseriesRequests = new ArrayList<>();
    private EngineAdapter adapter;

    @Before
    public void setUp() throws Exception {
        PriceStore store = new PriceStore();
        Map<Integer, PriceStore.ItemMapping> mapping = new HashMap<>();
        Map<Integer, PriceStore.Latest> latest = new HashMap<>();
        Map<Integer, PriceStore.Bucket> hour = new HashMap<>();
        for (int i = 1; i <= 5; i++) {
            int item = 1000 + i;
            mapping.put(item, new PriceStore.ItemMapping(item, "Item name " + i, true, 500, 0, 0, 0, "x.png"));
            int low = 10_000;
            int high = 10_000 + 1_500 * i;
            latest.put(item, new PriceStore.Latest(high, NOW - 60, low, NOW - 60));
            hour.put(item, new PriceStore.Bucket(NOW - 3600, high, 5000, low, 5000));
        }
        store.putMapping(mapping);
        store.putLatest(latest);
        store.putOneHour(hour);

        // a client that records the timeseries requests and never answers, so every fetch stays in flight
        WikiPriceClient wiki = new WikiPriceClient(null, null, store) {
            @Override
            public void timeseries(int itemId, String timestep, Listener<List<TimeseriesPoint>> listener) {
                timeseriesRequests.add(itemId + ":" + timestep);
            }
        };

        Gson gson = new Gson();
        Filepath dir = Filepath.Unchecked.getRooted(folder.getRoot().toPath());
        Persistance persistance = new Persistance(gson, dir);
        executor = Executors.newSingleThreadScheduledExecutor();
        AccountSuggestionPreferencesRS accountPrefs =
                new AccountSuggestionPreferencesRS(persistance, gson, executor, new OsrsLoginRS());
        // the guard modes come from the test, everything else from the real defaults
        SuggestionPreferencesManager prefs = new SuggestionPreferencesManager(persistance, gson, executor, accountPrefs) {
            @Override
            public synchronized GuardModes getGuardModes() {
                return modes;
            }
        };
        Client client = (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class},
                (p, m, a) -> null);
        adapter = new EngineAdapter(store, wiki, prefs, new LocalTradeTracker(gson),
                new OfferManager(persistance, gson, executor), new GrandExchangeUncollectedManager(client));
    }

    @After
    public void tearDown() {
        executor.shutdownNow();
    }

    private static AccountStatus richStatus() {
        AccountStatus s = new AccountStatus();
        Inventory inv = new Inventory();
        inv.add(new RSItem(995, 5_000_000L));
        s.setInventory(inv);
        s.setWorldMember(true);
        return s;
    }

    @Test
    public void theWorldDecidesF2pWorldInBothSettingsBuilds() {
        adapter.computeSuggestion(richStatus(), ACC, NOW);
        assertFalse(adapter.getLastComputation().settings.f2pWorld);

        // G1 SHADOW makes the adapter rebuild the settings for the history gate: the world must carry over
        modes = GuardModes.defaults().with(GuardModes.Guard.G1, GuardMode.SHADOW);
        AccountStatus f2p = richStatus();
        f2p.setWorldMember(false);
        adapter.computeSuggestion(f2p, ACC, NOW);
        EngineAdapter.Computation c = adapter.getLastComputation();
        assertTrue(c.settings.requireHistory);
        assertTrue(c.settings.f2pWorld);
    }

    @Test
    public void defaultsRequestNoHistoryAndHoldNoBuy() {
        assertFalse(modes.needsHistory());

        Suggestion s = adapter.computeSuggestion(richStatus(), ACC, NOW);

        assertTrue("no history is downloaded: " + timeseriesRequests, timeseriesRequests.isEmpty());
        EngineAdapter.Computation c = adapter.getLastComputation();
        assertFalse(c.settings.requireHistory);
        assertTrue(c.settings.historyReadyIds.isEmpty());
        assertEquals(s.getMessage() + " / " + c.suggestion, SuggestionType.BUY, s.getType());
    }

    @Test
    public void g1ShadowRequestsHistoryAndHoldsBuys() {
        modes = GuardModes.defaults().with(GuardModes.Guard.G1, GuardMode.SHADOW);
        assertTrue(modes.needsHistory());

        Suggestion s = adapter.computeSuggestion(richStatus(), ACC, NOW);

        assertFalse("history is requested", timeseriesRequests.isEmpty());
        assertTrue(timeseriesRequests.toString(), timeseriesRequests.contains("1005:5m"));
        assertTrue(timeseriesRequests.contains("1005:1h"));
        EngineAdapter.Computation c = adapter.getLastComputation();
        assertTrue(c.settings.requireHistory);
        // no fetch has finished, so no item is ready and no BUY is let through
        assertTrue(c.settings.historyReadyIds.isEmpty());
        assertFalse(s.getType() == SuggestionType.BUY);
    }
}
