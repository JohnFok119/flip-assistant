package com.flipassistant.local;

import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Candidate;
import com.flipassistant.engine.GeTax;
import com.flipassistant.engine.GuardModes;
import com.flipassistant.engine.Holding;
import com.flipassistant.engine.Horizon;
import com.flipassistant.engine.ItemEvaluator;
import com.flipassistant.engine.ItemHistory;
import com.flipassistant.engine.ItemMarket;
import com.flipassistant.engine.Market;
import com.flipassistant.engine.ReasonCode;
import com.flipassistant.engine.Settings;
import com.flipassistant.engine.SkipKey;
import com.flipassistant.engine.SkipList;
import com.flipassistant.engine.Slot;
import com.flipassistant.engine.SuggestionEngine;
import com.flipassistant.engine.WaitStats;
import com.flipassistant.model.AccountStatus;
import com.flipassistant.model.GrandExchangeUncollectedManager;
import com.flipassistant.model.ItemPrice;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferManager;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.RiskLevel;
import com.flipassistant.model.SavedOffer;
import com.flipassistant.model.StatusOfferList;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionPreferencesManager;
import com.flipassistant.model.SuggestionType;
import com.flipassistant.prices.PriceStore;
import com.flipassistant.prices.WikiPriceClient;
import com.flipassistant.ui.graph.model.Data;
import com.google.gson.Gson;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.game.ItemManager;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Glue between the plugin and the pure suggestion engine. Turns the Wiki price store, the player's Grand
 * Exchange state, the locally tracked trades and the settings into engine inputs, and turns the engine's
 * answer back into the {@link Suggestion} the UI already understands.
 */
@Slf4j
@Singleton
public class EngineAdapter {

    /** Timeframe (minutes) at or below which the Quick horizon is used; above it, Swing. */
    public static final int QUICK_MAX_TIMEFRAME_MINUTES = 30;
    /**
     * The one saved timeframe (minutes) that selects the Long horizon: the Long button stores exactly this, and only
     * this value maps to Long. Every other saved value keeps its old Quick or Swing meaning.
     */
    public static final int LONG_TIMEFRAME_MINUTES = 24 * 60 + 1;
    static final int COINS_ITEM_ID = 995;
    static final int F2P_SLOTS = StatusOfferList.NUM_F2P_SLOTS;
    static final int HOUR_SECONDS = 3600;
    static final int DAY_SECONDS = 24 * HOUR_SECONDS;
    /** How many ranked BUY candidates the side panel's "Next up" list shows. */
    public static final int NEXT_UP_COUNT = 3;

    private final PriceStore priceStore;
    private final WikiPriceClient wikiPriceClient;
    private final SuggestionPreferencesManager preferences;
    private final LocalTradeTracker tradeTracker;
    private final OfferManager offerManager;
    private final GrandExchangeUncollectedManager uncollectedManager;
    private final ItemManager itemManager;
    /** The bundled per-item fill stats, loaded once (empty when the resource is missing). */
    private final WaitStats waitStats;
    private final SkipList skips = new SkipList();
    private final com.flipassistant.engine.AbortHold abortHold = new com.flipassistant.engine.AbortHold();
    private final AtomicInteger nextSuggestionId = new AtomicInteger(1);

    /** Without an item manager: no guide prices. */
    public EngineAdapter(PriceStore priceStore,
                         WikiPriceClient wikiPriceClient,
                         SuggestionPreferencesManager preferences,
                         LocalTradeTracker tradeTracker,
                         OfferManager offerManager,
                         GrandExchangeUncollectedManager uncollectedManager) {
        this(priceStore, wikiPriceClient, preferences, tradeTracker, offerManager, uncollectedManager, null);
    }

    /** Without a Gson: no wait stats (empty). */
    public EngineAdapter(PriceStore priceStore,
                         WikiPriceClient wikiPriceClient,
                         SuggestionPreferencesManager preferences,
                         LocalTradeTracker tradeTracker,
                         OfferManager offerManager,
                         GrandExchangeUncollectedManager uncollectedManager,
                         ItemManager itemManager) {
        this(priceStore, wikiPriceClient, preferences, tradeTracker, offerManager, uncollectedManager, itemManager,
                null);
    }

    @Inject
    public EngineAdapter(PriceStore priceStore,
                         WikiPriceClient wikiPriceClient,
                         SuggestionPreferencesManager preferences,
                         LocalTradeTracker tradeTracker,
                         OfferManager offerManager,
                         GrandExchangeUncollectedManager uncollectedManager,
                         ItemManager itemManager,
                         Gson gson) {
        this.waitStats = gson == null ? WaitStats.empty() : new WaitStatsLoader(gson).load();
        this.itemManager = itemManager;
        this.priceStore = priceStore;
        this.wikiPriceClient = wikiPriceClient;
        this.preferences = preferences;
        this.tradeTracker = tradeTracker;
        this.offerManager = offerManager;
        this.uncollectedManager = uncollectedManager;
    }

    // ---------------------------------------------------------------- live entry points

    /** The player skipped a BUY: leave this item out of BUY candidates for the skip cooldown. Memory only. */
    public void skipItem(int itemId, long nowSec) {
        skips.skip(itemId, nowSec);
    }

    /** The player skipped a suggestion of any type: the engine leaves it out for the skip cooldown. Memory only. */
    public void skip(SkipKey key, long nowSec) {
        skips.skip(key, nowSec);
    }

    // the account the skips and the last computation belong to; 0 = none yet
    private long computedForAccount;

    /**
     * Skips, the last computation and Next up belong to one account. Called with the account every computation is
     * for: when it differs from the previous one, all three are dropped.
     */
    synchronized void switchAccount(long accountHash) {
        if (computedForAccount != 0 && computedForAccount != accountHash) {
            skips.clear();
            clearComputation();
        }
        computedForAccount = accountHash;
    }

    /** Drops the last computation and Next up (the previous session's picture); the skips stay until the account changes. */
    public void clearComputation() {
        lastComputation = null;
        nextUp = Collections.emptyList();
        if (capitalView != null) {
            publishCapital(null);
        }
    }

    /** The skips still held at nowSec, any type. For tests and diagnostics. */
    java.util.Set<SkipKey> activeSkips(long nowSec) {
        return skips.activeKeys(nowSec);
    }

    /** The minimum predicted profit used when the setting is Auto: a fraction of total capital. */
    public static long autoMinProfit(long totalCapital) {
        return Math.round(totalCapital * com.flipassistant.engine.EngineDefaults.MIN_PROFIT_AUTO_FRACTION);
    }

    /** A chosen min profit unchanged; Auto (null) becomes {@link #autoMinProfit}. */
    public static long effectiveMinProfit(Long chosen, long totalCapital) {
        return chosen != null ? chosen : autoMinProfit(totalCapital);
    }

    /** The next suggestion from the local engine. Call on the client thread. */
    public Suggestion computeSuggestion(AccountStatus status, long accountHash, long nowSec) {
        switchAccount(accountHash);
        if (!priceStore.ready()) {
            // the prices are still loading: any BUY, SELL, MODIFY or ABORT would be worked out from partial data
            return loadingPricesSuggestion(nextSuggestionId.getAndIncrement(), nowSec);
        }
        GuardModes activeModes = preferences.getGuardModes();
        boolean guardsActive = activeModes.anyActive();
        // only G1, G3 and G4 read price history; with them OFF nothing is downloaded and no BUY waits for it
        boolean historyNeeded = activeModes.needsHistory();
        Market market = buildMarket(priceStore, nowSec,
                historyNeeded ? cachedHistories() : Collections.<Integer, ItemHistory>emptyMap(), null, waitStats);

        List<SavedOffer> saved = new ArrayList<>();
        Set<Integer> slotsWithUncollected = new java.util.HashSet<>();
        Map<Integer, Long> uncollectedUnitsBySlot = new HashMap<>();
        for (int slot = 0; slot < StatusOfferList.NUM_SLOTS; slot++) {
            saved.add(offerManager.loadOffer(accountHash, slot));
            Map<Integer, Long> inSlot = uncollectedManager.loadSlotUncollected(accountHash, slot);
            for (long qty : inSlot.values()) {
                if (qty > 0) {
                    slotsWithUncollected.add(slot);
                    break;
                }
            }
            Offer slotOffer = slot < status.getOffers().size() ? status.getOffers().get(slot) : null;
            if (slotOffer != null) {
                uncollectedUnitsBySlot.put(slot, inSlot.getOrDefault(slotOffer.getItemId(), 0L));
            }
        }
        boolean members = status.isWorldMember() || status.isAccountMember();
        List<Holding> trackedHoldings = tradeTracker.holdings(accountHash);
        boolean useBankCoins = preferences.isUseBankCoins();
        boolean bankSeen = bankSeen(status);
        long bankCoinsInBank = bankSeen ? bankCoins(status.getBankInventory()) : 0L;
        Account account = buildAccount(market,
                status.getInventory().getTotalGp(),
                status.getUncollected(),
                status.getOffers(),
                saved,
                slotsWithUncollected,
                trackedHoldings,
                tradeTracker.buyLimitUsage(accountHash),
                preferences.getEffectiveReservedSlots(),
                members,
                nowSec,
                tradeTracker.averageBuyPrices(accountHash),
                uncollectedUnitsBySlot,
                carriedUnits(status, trackedHoldings),
                useBankCoins ? bankCoinsInBank : 0L,
                bankSeen);

        GuardModes guardModes = preferences.getGuardModes();
        Settings settings = buildSettings(preferences.getTimeframe(), preferences.getRiskLevel(),
                effectiveMinProfit(preferences.getMinPredictedProfit(), account.totalCapital),
                preferences.getMinMarginPercent(),
                preferences.isF2pOnlyMode(), preferences.isSellOnlyMode(),
                preferences.blockedItems(), preferences.getMaxSharePercent(), preferences.getStopLossPercent(),
                preferences.getMinHourlyVolume(), skips.active(nowSec), skips.activeKeys(nowSec),
                guardModes, Collections.<Integer>emptySet(), false)
                // members items cannot be traded on a free-to-play world, whatever the F2P-only setting says
                .withF2pWorld(!status.isWorldMember());
        if (guardsActive) {
            // the raw top 10 (no history gate) decides whose history to load; a BUY waits until its history is in
            // (or its fetch failed, so a failing fetch never blocks buying for good)
            List<Candidate> raw = SuggestionEngine.topCandidates(market, account, settings, HISTORY_TOP_N);
            Set<Integer> wanted = new java.util.LinkedHashSet<>();
            for (Candidate c : raw) {
                wanted.add(c.itemId);
            }
            if (historyNeeded) {
                wanted.add(NATURE_RUNE_ITEM_ID);
                for (int itemId : wanted) {
                    requestHistory(itemId, nowSec);
                }
                settings = buildSettings(preferences.getTimeframe(), preferences.getRiskLevel(),
                        settings.minProfit, settings.minMarginPercent, settings.f2pOnly, settings.sellOnly,
                        preferences.blockedItems(), preferences.getMaxSharePercent(), preferences.getStopLossPercent(),
                        preferences.getMinHourlyVolume(), settings.skippedItemIds, settings.skippedKeys,
                        guardModes, historyReadyIds(), true).withF2pWorld(settings.f2pWorld);
            }
            // guide prices only for the few items the guards read: the candidates, the nature rune, the ready ones
            Set<Integer> guideIds = new java.util.HashSet<>(wanted);
            guideIds.addAll(settings.historyReadyIds);
            market = withGuidePrices(market, guideIds, guideLookup);
        }

        com.flipassistant.engine.Suggestion engineSuggestion = SuggestionEngine.suggest(market, account, settings, abortHold);
        log.debug("engine suggestion: {}", engineSuggestion);
        int id = nextSuggestionId.getAndIncrement();
        lastComputation = new Computation(id, nowSec, engineSuggestion, account, settings, preferences.getTimeframe(), market);
        publishCapital(new CapitalView(account.totalCapital - account.bankCoins, bankCoinsInBank, bankSeen));
        // the same ranking the engine just used, so "Next up" never disagrees with the suggestion
        nextUp = settings.sellOnly ? Collections.<NextUpEntry>emptyList()
                : nextUpEntries(SuggestionEngine.topCandidates(market, account, settings, NEXT_UP_COUNT + 1),
                engineSuggestion, settings.horizon, priceStore, NEXT_UP_COUNT);
        Suggestion model = toModelSuggestion(engineSuggestion, account.slots, priceStore, id, nowSec,
                tradeTracker.averageBuyPrices(accountHash), withdrawGp(engineSuggestion, account));
        String openBank = openBankMessage(engineSuggestion, status, trackedHoldings, priceStore);
        if (openBank != null) {
            model.setMessage(openBank);
        }
        return model;
    }

    /**
     * The message for a WAIT that exists only because a sell was held back: "Open your bank to check &lt;item&gt;".
     * Null when the engine suggested anything else, or no tracked item is unverified. An item is unverified when the
     * bank was not seen, it is not in the inventory, and the inventory + GE units fall short of the tracked quantity.
     */
    static String openBankMessage(com.flipassistant.engine.Suggestion s, AccountStatus status, List<Holding> tracked,
                                  PriceStore store) {
        if (s.type != com.flipassistant.engine.SuggestionType.WAIT || status == null || bankSeen(status)
                || (s.reason != ReasonCode.NOTHING_TO_DO && s.reason != ReasonCode.WAIT_SELL_ONLY)) {
            return null;
        }
        Map<Integer, Long> carried = carriedUnits(status, tracked);
        Map<Integer, Long> inGe = new HashMap<>();
        for (int i = 0; i < status.getOffers().size(); i++) {
            Offer o = status.getOffers().get(i);
            if (o == null || o.getStatus() == OfferStatus.EMPTY) {
                continue;
            }
            long filled = o.getAmountTraded();
            inGe.merge(o.getItemId(), o.getStatus() == OfferStatus.BUY ? filled
                    : Math.max(0L, (long) o.getAmountTotal() - filled), Long::sum);
        }
        for (Holding h : tracked) {
            long have = carried.getOrDefault(h.itemId, 0L);
            if (h.quantity > 0 && have <= 0 && have + inGe.getOrDefault(h.itemId, 0L) < h.quantity) {
                PriceStore.ItemMapping m = store.getMapping(h.itemId);
                return "Open your bank to check " + (m != null && m.name != null ? m.name : "item " + h.itemId);
            }
        }
        return null;
    }

    /**
     * The capital behind the last computation, for the risk gp bar. {@code baseCapital} is the total capital without
     * any bank coins; {@code bankCoins} is what the bank holds in coins and platinum (0 when {@code bankSeen} is false).
     * The bar adds the bank coins itself when the toggle is on, so a toggle change shows at once.
     */
    public static final class CapitalView {
        public final long baseCapital;
        public final long bankCoins;
        public final boolean bankSeen;

        public CapitalView(long baseCapital, long bankCoins, boolean bankSeen) {
            this.baseCapital = baseCapital;
            this.bankCoins = bankCoins;
            this.bankSeen = bankSeen;
        }

        /** Total capital with the bank coins counted only when asked and seen. */
        public long totalCapital(boolean useBankCoins) {
            return baseCapital + (useBankCoins && bankSeen ? bankCoins : 0L);
        }
    }

    private volatile CapitalView capitalView;
    private final List<Consumer<CapitalView>> capitalListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** The capital of the most recent computation, or null before the first (or after an account switch). */
    public CapitalView getCapitalView() {
        return capitalView;
    }

    /** Called with each new capital (null when it is dropped), on the thread that computed it (the client thread). */
    public void addCapitalListener(Consumer<CapitalView> listener) {
        capitalListeners.add(listener);
    }

    private void publishCapital(CapitalView view) {
        capitalView = view;
        for (Consumer<CapitalView> l : capitalListeners) {
            try {
                l.accept(view);
            } catch (RuntimeException e) {
                log.warn("capital listener failed", e);
            }
        }
    }

    /**
     * The engine objects behind one suggestion, kept so the suggestion logger can record what the engine saw.
     * Read only: nothing here feeds back into the engine.
     */
    public static final class Computation {
        public final int suggestionId;
        public final long nowSec;
        public final com.flipassistant.engine.Suggestion suggestion;
        public final Account account;
        public final Settings settings;
        public final int timeframeMinutes;
        /** The market the engine saw, with history and guide price attached; null when not recorded. */
        public final Market market;

        public Computation(int suggestionId, long nowSec, com.flipassistant.engine.Suggestion suggestion, Account account,
                    Settings settings, int timeframeMinutes) {
            this(suggestionId, nowSec, suggestion, account, settings, timeframeMinutes, null);
        }

        public Computation(int suggestionId, long nowSec, com.flipassistant.engine.Suggestion suggestion, Account account,
                    Settings settings, int timeframeMinutes, Market market) {
            this.market = market;
            this.suggestionId = suggestionId;
            this.nowSec = nowSec;
            this.suggestion = suggestion;
            this.account = account;
            this.settings = settings;
            this.timeframeMinutes = timeframeMinutes;
        }
    }

    // ---------------------------------------------------------------- guard history cache

    static final int HISTORY_TOP_N = 10;
    public static final int NATURE_RUNE_ITEM_ID = com.flipassistant.engine.EngineDefaults.NATURE_RUNE_ITEM_ID;
    static final long HISTORY_TTL_SEC = 10 * 60;

    /** One cached fetch result: the history, or a failed mark (history null). */
    static final class HistoryEntry {
        final ItemHistory history;
        final long atSec;

        HistoryEntry(ItemHistory history, long atSec) {
            this.history = history;
            this.atSec = atSec;
        }
    }

    private final Map<Integer, HistoryEntry> historyCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<Integer> historyInFlight = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** The histories held now (a stale one stays in use while its refresh runs). */
    private Map<Integer, ItemHistory> cachedHistories() {
        Map<Integer, ItemHistory> out = new HashMap<>();
        for (Map.Entry<Integer, HistoryEntry> e : historyCache.entrySet()) {
            if (e.getValue().history != null) {
                out.put(e.getKey(), e.getValue().history);
            }
        }
        return out;
    }

    /** Items with a history or a failed mark: BUYs for them are no longer held back. */
    private Set<Integer> historyReadyIds() {
        return new java.util.HashSet<>(historyCache.keySet());
    }

    /** Looks up a guide price; replaceable in tests. */
    private volatile java.util.function.Function<Integer, Long> guideLookup = this::guidePriceOf;

    void setGuideLookup(java.util.function.Function<Integer, Long> lookup) {
        this.guideLookup = lookup;
    }

    /** The market with a guide price attached to just these items; no lookups for the rest. */
    static Market withGuidePrices(Market market, Set<Integer> itemIds,
                                  java.util.function.Function<Integer, Long> lookup) {
        List<ItemMarket> replaced = new ArrayList<>();
        for (int itemId : itemIds) {
            ItemMarket m = market.get(itemId);
            if (m != null) {
                replaced.add(m.withGuidePrice(lookup.apply(itemId)));
            }
        }
        return market.withItems(replaced);
    }

    private Long guidePriceOf(Integer itemId) {
        if (itemManager == null) {
            return null;
        }
        long price = itemManager.getItemPrice(itemId);
        return price > 0 ? Long.valueOf(price) : null;
    }

    /** Fetches 5m and 1h series for one item unless a fresh result is cached or a fetch is already running. */
    private void requestHistory(int itemId, long nowSec) {
        HistoryEntry cached = historyCache.get(itemId);
        if (cached != null && nowSec - cached.atSec < HISTORY_TTL_SEC) {
            return;
        }
        if (wikiPriceClient == null || !historyInFlight.add(itemId)) {
            return;
        }
        final class Join {
            volatile List<WikiPriceClient.TimeseriesPoint> five;
            volatile List<WikiPriceClient.TimeseriesPoint> hour;
            volatile boolean failed;
            final AtomicInteger remaining = new AtomicInteger(2);

            void done() {
                if (remaining.decrementAndGet() != 0) {
                    return;
                }
                long at = System.currentTimeMillis() / 1000;
                HistoryEntry entry;
                try {
                    entry = failed || five == null || hour == null ? new HistoryEntry(null, at)
                            : new HistoryEntry(ItemHistory.of(buckets(five), buckets(hour), at), at);
                } catch (RuntimeException e) {
                    log.warn("error building history for item {}", itemId, e);
                    entry = new HistoryEntry(null, at);
                }
                // a failed refresh keeps an older good history in place
                HistoryEntry old = historyCache.get(itemId);
                if (entry.history != null || old == null || old.history == null) {
                    historyCache.put(itemId, entry);
                } else {
                    historyCache.put(itemId, new HistoryEntry(old.history, at));
                }
                historyInFlight.remove(itemId);
            }
        }
        Join join = new Join();
        wikiPriceClient.timeseries(itemId, "5m", new WikiPriceClient.Listener<List<WikiPriceClient.TimeseriesPoint>>() {
            @Override
            public void onSuccess(List<WikiPriceClient.TimeseriesPoint> r) {
                join.five = r;
                join.done();
            }

            @Override
            public void onFailure(Throwable error) {
                join.failed = true;
                join.done();
            }
        });
        wikiPriceClient.timeseries(itemId, "1h", new WikiPriceClient.Listener<List<WikiPriceClient.TimeseriesPoint>>() {
            @Override
            public void onSuccess(List<WikiPriceClient.TimeseriesPoint> r) {
                join.hour = r;
                join.done();
            }

            @Override
            public void onFailure(Throwable error) {
                join.failed = true;
                join.done();
            }
        });
    }

    static List<ItemHistory.Bucket> buckets(List<WikiPriceClient.TimeseriesPoint> points) {
        List<ItemHistory.Bucket> out = new ArrayList<>();
        if (points != null) {
            for (WikiPriceClient.TimeseriesPoint p : points) {
                out.add(new ItemHistory.Bucket(p.timestamp,
                        p.avgHighPrice == null ? null : Long.valueOf(p.avgHighPrice),
                        p.avgLowPrice == null ? null : Long.valueOf(p.avgLowPrice)));
            }
        }
        return out;
    }

    volatile Computation lastComputation;
    volatile List<NextUpEntry> nextUp = Collections.emptyList();

    /** The WAIT shown while the Wiki prices load. It carries no item, price or quantity and is never logged. */
    static Suggestion loadingPricesSuggestion(int id, long nowSec) {
        Suggestion out = new Suggestion();
        out.setId(id);
        out.setTimeIssued(Instant.ofEpochSecond(nowSec));
        out.setHold(false);
        out.setBankItems(new HashMap<>());
        out.setGraphData(null);
        out.setType(SuggestionType.WAIT);
        out.setBoxId(-1);
        out.setItemId(0);
        out.setName("");
        out.setPrice(0);
        out.setQuantity(0);
        out.setMessage(Suggestion.LOADING_PRICES_MESSAGE);
        return out;
    }

    /** The ranked BUY candidates after the current suggestion (read only), from the most recent {@link #computeSuggestion}. */
    public List<NextUpEntry> getNextUp() {
        return nextUp;
    }

    /** The inputs and engine answer of the most recent {@link #computeSuggestion}, or null before the first. */
    public Computation getLastComputation() {
        return lastComputation;
    }

    /** Engine buy and sell price (Quick horizon) for one item, or null when there is no market data. */
    public ItemPrice itemPrice(int itemId, long nowSec) {
        return itemPrice(toItemMarket(priceStore, itemId), "");
    }

    /** Engine fill-time estimate (hours) for an offer of this side and quantity now; 0 = unknown. */
    public double expectedFillHours(int itemId, boolean buy, long quantity, long nowSec) {
        double volumeEstimate = ItemEvaluator.fillHours(toItemMarket(priceStore, itemId), buy, quantity);
        // a Long offer is timed by the item's median fill hours, so it is not re-priced after the short volume estimate
        // (the handler does not pass the horizon: the one in force now is the saved timeframe's)
        if (preferences != null && horizonFor(preferences.getTimeframe()) == Horizon.LONG) {
            WaitStats.WaitStat stat = waitStats.get(itemId);
            if (stat != null && stat.medianHours != null) {
                return Math.max(volumeEstimate, stat.medianHours);
            }
        }
        return volumeEstimate;
    }

    /**
     * Loads the price graph data for an item from the Wiki timeseries (5m and 1h) plus the latest prices.
     * Async: the consumer runs on an OkHttp thread, never on the client thread. A non-empty message on
     * the ItemPrice means the graph could not be built.
     */
    public void fetchItemPriceWithGraph(int itemId, Consumer<ItemPrice> consumer) {
        final class Join {
            volatile List<WikiPriceClient.TimeseriesPoint> five;
            volatile List<WikiPriceClient.TimeseriesPoint> hour;
            volatile boolean failed;
            final AtomicInteger remaining = new AtomicInteger(2);

            void done() {
                if (remaining.decrementAndGet() != 0) {
                    return;
                }
                long now = System.currentTimeMillis() / 1000;
                ItemPrice result;
                try {
                    result = failed ? null : graphItemPrice(itemId, five, hour, now);
                } catch (RuntimeException e) {
                    log.warn("error building graph data for item {}", itemId, e);
                    result = null;
                }
                consumer.accept(result != null ? result : new ItemPrice(0, 0, GRAPH_ERROR_MESSAGE, null));
            }
        }
        Join join = new Join();
        wikiPriceClient.timeseries(itemId, "5m", new WikiPriceClient.Listener<List<WikiPriceClient.TimeseriesPoint>>() {
            @Override
            public void onSuccess(List<WikiPriceClient.TimeseriesPoint> r) {
                join.five = r;
                join.done();
            }

            @Override
            public void onFailure(Throwable error) {
                join.failed = true;
                join.done();
            }
        });
        wikiPriceClient.timeseries(itemId, "1h", new WikiPriceClient.Listener<List<WikiPriceClient.TimeseriesPoint>>() {
            @Override
            public void onSuccess(List<WikiPriceClient.TimeseriesPoint> r) {
                join.hour = r;
                join.done();
            }

            @Override
            public void onFailure(Throwable error) {
                join.failed = true;
                join.done();
            }
        });
    }

    static final String GRAPH_ERROR_MESSAGE = "No Wiki price data for this item yet.";

    private ItemPrice graphItemPrice(int itemId, List<WikiPriceClient.TimeseriesPoint> five,
                                     List<WikiPriceClient.TimeseriesPoint> hour, long nowSec) {
        ItemMarket m = toItemMarket(priceStore, itemId);
        Long buy = ItemEvaluator.buyPrice(m, Horizon.QUICK);
        Long sell = ItemEvaluator.sellPrice(m, Horizon.QUICK);
        PriceStore.ItemMapping mapping = priceStore.getMapping(itemId);
        Data data = buildGraphData(itemId, mapping == null ? null : mapping.name, priceStore.getLatest(itemId),
                five, hour, buy == null ? 0 : buy, sell == null ? 0 : sell, nowSec);
        if (data == null) {
            return null;
        }
        return new ItemPrice(sell == null ? 0 : sell, buy == null ? 0 : buy, "", data);
    }

    // ---------------------------------------------------------------- pure conversions (unit tested)

    /** Timeframe up to 30 minutes is QUICK; anything longer is SWING. */
    static Horizon horizonFor(int timeframeMinutes) {
        if (timeframeMinutes == LONG_TIMEFRAME_MINUTES) {
            return Horizon.LONG;
        }
        return timeframeMinutes <= QUICK_MAX_TIMEFRAME_MINUTES ? Horizon.QUICK : Horizon.SWING;
    }

    public static com.flipassistant.engine.RiskLevel toEngineRisk(RiskLevel risk) {
        if (risk == null) {
            return com.flipassistant.engine.RiskLevel.MEDIUM;
        }
        switch (risk) {
            case LOW:
                return com.flipassistant.engine.RiskLevel.LOW;
            case HIGH:
                return com.flipassistant.engine.RiskLevel.HIGH;
            case CUSTOM:
                return com.flipassistant.engine.RiskLevel.CUSTOM;
            default:
                return com.flipassistant.engine.RiskLevel.MEDIUM;
        }
    }

    /** minProfit null (no setting) means no minimum, 0 gp. */
    static Settings buildSettings(int timeframeMinutes, RiskLevel risk, Long minProfit, boolean f2pOnly,
                                  boolean sellOnly, Collection<Integer> blockedItemIds) {
        return new Settings(toEngineRisk(risk), horizonFor(timeframeMinutes), minProfit == null ? 0L : minProfit,
                f2pOnly, sellOnly, new java.util.HashSet<>(blockedItemIds));
    }

    /**
     * Same as above plus the optional thresholds (percents are divided by 100) and the items currently skipped.
     * The thresholds are the player's Custom values: they apply only under the Custom risk level, where an empty
     * one (null) uses Medium's value. Under Low, Medium and High they are ignored and the level's own apply.
     */
    static Settings buildSettings(int timeframeMinutes, RiskLevel risk, Long minProfit, boolean f2pOnly,
                                  boolean sellOnly, Collection<Integer> blockedItemIds, Double maxSharePercent,
                                  Double stopLossPercent, Long minHourlyVolume, Set<Integer> skippedItemIds) {
        return buildSettings(timeframeMinutes, risk, minProfit, f2pOnly, sellOnly, blockedItemIds, maxSharePercent,
                stopLossPercent, minHourlyVolume, skippedItemIds, Collections.<SkipKey>emptySet());
    }

    /** Same, and every skip held (any suggestion type, see {@link SkipKey}). */
    static Settings buildSettings(int timeframeMinutes, RiskLevel risk, Long minProfit, boolean f2pOnly,
                                  boolean sellOnly, Collection<Integer> blockedItemIds, Double maxSharePercent,
                                  Double stopLossPercent, Long minHourlyVolume, Set<Integer> skippedItemIds,
                                  Set<SkipKey> skippedKeys) {
        return buildSettings(timeframeMinutes, risk, minProfit, 0.0, f2pOnly, sellOnly, blockedItemIds,
                maxSharePercent, stopLossPercent, minHourlyVolume, skippedItemIds, skippedKeys);
    }

    /** Same, and the minimum margin percent after tax (0 or less = off). */
    static Settings buildSettings(int timeframeMinutes, RiskLevel risk, Long minProfit, double minMarginPercent,
                                  boolean f2pOnly, boolean sellOnly, Collection<Integer> blockedItemIds,
                                  Double maxSharePercent, Double stopLossPercent, Long minHourlyVolume,
                                  Set<Integer> skippedItemIds, Set<SkipKey> skippedKeys) {
        return buildSettings(timeframeMinutes, risk, minProfit, minMarginPercent, f2pOnly, sellOnly, blockedItemIds,
                maxSharePercent, stopLossPercent, minHourlyVolume, skippedItemIds, skippedKeys,
                GuardModes.defaults(), Collections.<Integer>emptySet(), false);
    }

    /** Same, and the guard modes plus the history gate. */
    static Settings buildSettings(int timeframeMinutes, RiskLevel risk, Long minProfit, double minMarginPercent,
                                  boolean f2pOnly, boolean sellOnly, Collection<Integer> blockedItemIds,
                                  Double maxSharePercent, Double stopLossPercent, Long minHourlyVolume,
                                  Set<Integer> skippedItemIds, Set<SkipKey> skippedKeys,
                                  GuardModes guardModes, Set<Integer> historyReadyIds, boolean requireHistory) {
        boolean custom = risk == RiskLevel.CUSTOM;
        return new Settings(toEngineRisk(risk), horizonFor(timeframeMinutes), minProfit == null ? 0L : minProfit,
                minMarginPercent, f2pOnly, sellOnly, new java.util.HashSet<>(blockedItemIds),
                custom && maxSharePercent != null ? maxSharePercent / 100.0 : null,
                custom && stopLossPercent != null ? stopLossPercent / 100.0 : null,
                custom ? minHourlyVolume : null, skippedItemIds, skippedKeys,
                guardModes, historyReadyIds, requireHistory);
    }

    /** Max share of total capital per item for a level: its default, or under Custom the player's value (null = Medium's). */
    public static double maxShareFor(RiskLevel level, Double customMaxSharePercent) {
        if (level == RiskLevel.CUSTOM && customMaxSharePercent != null) {
            return customMaxSharePercent / 100.0;
        }
        return toEngineRisk(level).maxShare;
    }

    /** Stop-loss (fraction below the buy) for a level: its default, or under Custom the player's value (null = Medium's). */
    public static double stopLossFor(RiskLevel level, Double customStopLossPercent) {
        if (level == RiskLevel.CUSTOM && customStopLossPercent != null) {
            return customStopLossPercent / 100.0;
        }
        return toEngineRisk(level).stopLoss;
    }

    static final int PLATINUM_TOKENS_ITEM_ID = 13204;

    /** True once the bank's contents were seen this session (the bank state keeps the last container it saw). */
    static boolean bankSeen(AccountStatus status) {
        return status != null && status.isBankAvailable() && status.getBankInventory() != null;
    }

    /** Coins plus platinum tokens (1,000 gp each) in a bank item map. */
    static long bankCoins(Map<Integer, Integer> bankItems) {
        if (bankItems == null) {
            return 0L;
        }
        return Math.max(0, bankItems.getOrDefault(COINS_ITEM_ID, 0))
                + 1000L * Math.max(0, bankItems.getOrDefault(PLATINUM_TOKENS_ITEM_ID, 0));
    }

    /**
     * Gp the player must withdraw from the bank before a BUY: its cost beyond the coins they carry. Only when bank
     * coins are counted (and so the buy may have been sized by them). 0 for anything else, or when the carried coins
     * already cover it.
     */
    static long withdrawGp(com.flipassistant.engine.Suggestion s, Account account) {
        if (s == null || s.type != com.flipassistant.engine.SuggestionType.BUY || account == null
                || account.bankCoins <= 0) {
            return 0L;
        }
        return Math.max(0L, s.price * s.quantity - account.carriedCash());
    }

    static String withdrawMessage(long gp) {
        return "Withdraw " + java.text.NumberFormat.getIntegerInstance(java.util.Locale.ENGLISH).format(gp)
                + " gp from bank first";
    }

    /** One engine ItemMarket from the price store. Missing pieces stay null / 0. */
    static ItemMarket toItemMarket(PriceStore store, int itemId) {
        return toItemMarket(store, itemId, null, null);
    }

    /** Same, with the guard history and guide price attached (either may be null). */
    static ItemMarket toItemMarket(PriceStore store, int itemId, ItemHistory history, Long guidePrice) {
        ItemMarket.Builder b = ItemMarket.builder(itemId);
        PriceStore.ItemMapping mapping = store.getMapping(itemId);
        if (mapping != null) {
            b.members(mapping.members);
            b.buyLimit(mapping.limit == null ? null : Long.valueOf(mapping.limit));
            b.highAlch(mapping.highalch > 0 ? Integer.valueOf(mapping.highalch) : null);
        }
        PriceStore.Latest latest = store.getLatest(itemId);
        if (latest != null) {
            b.latestHigh(latest.high == null ? null : Long.valueOf(latest.high), latest.highTime == null ? 0 : latest.highTime);
            b.latestLow(latest.low == null ? null : Long.valueOf(latest.low), latest.lowTime == null ? 0 : latest.lowTime);
        }
        PriceStore.Bucket hour = store.getOneHour(itemId);
        if (hour != null) {
            b.avg1h(hour.avgHighPrice == null ? null : Long.valueOf(hour.avgHighPrice),
                    hour.avgLowPrice == null ? null : Long.valueOf(hour.avgLowPrice));
            b.volume1h(hour.highPriceVolume, hour.lowPriceVolume);
        }
        // the latest completed 5m bucket (the poller stores it just after the boundary); its timestamp is its start
        PriceStore.Bucket five = store.getFiveMinute(itemId);
        if (five != null && (five.avgLowPrice != null || five.avgHighPrice != null)) {
            b.fiveMin(five.avgLowPrice == null ? null : Long.valueOf(five.avgLowPrice),
                    five.avgHighPrice == null ? null : Long.valueOf(five.avgHighPrice), five.timestamp);
            b.volume5m(five.highPriceVolume, five.lowPriceVolume);
        }
        // price24hAgo stays null for now
        b.history(history);
        b.guidePrice(guidePrice);
        return b.build();
    }

    /** Every mapped item that has latest-price data. */
    static Market buildMarket(PriceStore store, long nowSec) {
        return buildMarket(store, nowSec, Collections.<Integer, ItemHistory>emptyMap(), null);
    }

    /** Same, with cached histories and a guide price lookup (null = none) attached to each item. */
    static Market buildMarket(PriceStore store, long nowSec, Map<Integer, ItemHistory> histories,
                              java.util.function.Function<Integer, Long> guidePrices) {
        return buildMarket(store, nowSec, histories, guidePrices, WaitStats.empty());
    }

    /** Same, with the wait stats the Market carries (null = empty). */
    static Market buildMarket(PriceStore store, long nowSec, Map<Integer, ItemHistory> histories,
                              java.util.function.Function<Integer, Long> guidePrices, WaitStats waitStats) {
        List<ItemMarket> items = new ArrayList<>();
        for (Integer itemId : store.getAllMappings().keySet()) {
            if (store.getLatest(itemId) != null) {
                items.add(toItemMarket(store, itemId, histories.get(itemId),
                        guidePrices == null ? null : guidePrices.apply(itemId)));
            }
        }
        return new Market(nowSec, items, waitStats);
    }

    /**
     * Engine account state.
     * Cash = inventory gp + uncollected coins. Slots come from the GE offers, the saved placed-time and fill estimate,
     * and the uncollected flags. Holdings are the tracked ones minus the units already in sell offers (the unsold rest
     * of active and cancelled sells) and in running buys.
     * totalSlots is 8 for members and 3 for free-to-play.
     */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec) {
        return buildAccount(market, inventoryGp, uncollectedItems, offers, savedOffers, slotsWithUncollected,
                trackedHoldings, buyLimitUsage, reservedSlots, members, nowSec, Collections.<Integer, Long>emptyMap());
    }

    /** Same, with the average buy price per item, which sell offers carry so a re-price can keep break-even. */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec,
                                Map<Integer, Long> avgBuyByItem) {
        return buildAccount(market, inventoryGp, uncollectedItems, offers, savedOffers, slotsWithUncollected,
                trackedHoldings, buyLimitUsage, reservedSlots, members, nowSec, avgBuyByItem,
                Collections.<Integer, Long>emptyMap());
    }

    /**
     * Same, and the units waiting inside each slot (slot index to units of that slot's item). Units still inside a
     * running (active) BUY offer are not held: they cannot be sold or collected until the offer is over. A running
     * buy whose waiting units are unknown but whose slot is flagged uncollected counts every filled unit as inside.
     */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec,
                                Map<Integer, Long> avgBuyByItem,
                                Map<Integer, Long> uncollectedUnitsBySlot) {
        return buildAccount(market, inventoryGp, uncollectedItems, offers, savedOffers, slotsWithUncollected,
                trackedHoldings, buyLimitUsage, reservedSlots, members, nowSec, avgBuyByItem, uncollectedUnitsBySlot,
                null);
    }

    /**
     * Same, and the units of each item the player can actually have on them: inventory plus bank, per item id (see
     * {@link #carriedUnits}). When given, what the engine may sell of an item never exceeds those units plus the units
     * in the GE slots. The tracked holdings themselves are never reduced. Null = no cap (the bank was never seen).
     */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec,
                                Map<Integer, Long> avgBuyByItem,
                                Map<Integer, Long> uncollectedUnitsBySlot,
                                Map<Integer, Long> carriedUnits) {
        return buildAccount(market, inventoryGp, uncollectedItems, offers, savedOffers, slotsWithUncollected,
                trackedHoldings, buyLimitUsage, reservedSlots, members, nowSec, avgBuyByItem, uncollectedUnitsBySlot,
                carriedUnits, 0L);
    }

    /**
     * Same, and the bank coins to count as capital (0 when the toggle is off or the bank was never seen). The cash
     * to spend is the carried gp + uncollected coins + bank coins. The total capital is that cash + the gp locked in
     * the unfilled part of active buys + every tracked holding at its average buy price (units sitting in sell
     * offers and in running buys included: they are still the player's money).
     */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec,
                                Map<Integer, Long> avgBuyByItem,
                                Map<Integer, Long> uncollectedUnitsBySlot,
                                Map<Integer, Long> carriedUnits,
                                long bankCoins) {
        return buildAccount(market, inventoryGp, uncollectedItems, offers, savedOffers, slotsWithUncollected,
                trackedHoldings, buyLimitUsage, reservedSlots, members, nowSec, avgBuyByItem, uncollectedUnitsBySlot,
                carriedUnits, bankCoins, true);
    }

    /**
     * Same, and whether the bank was seen this session. When it was not, {@code carriedUnits} holds the inventory
     * units only: what may be sold is capped at those plus the units in the GE slots, and an item that is not in the
     * inventory at all is not offered for sale when that cap is below the tracked quantity. The units still count
     * as capital, and the stored holdings are never reduced.
     */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec,
                                Map<Integer, Long> avgBuyByItem,
                                Map<Integer, Long> uncollectedUnitsBySlot,
                                Map<Integer, Long> carriedUnits,
                                long bankCoins,
                                boolean bankSeen) {
        long uncollectedCoins = uncollectedItems == null ? 0L : uncollectedItems.getOrDefault(COINS_ITEM_ID, 0L);
        long countedBankCoins = Math.max(0L, bankCoins);
        long cash = inventoryGp + uncollectedCoins + countedBankCoins;
        long lockedInBuys = 0L;

        int totalSlots = members ? StatusOfferList.NUM_SLOTS : F2P_SLOTS;
        List<Slot> slots = new ArrayList<>();
        Map<Integer, Long> unitsInSellOffers = new HashMap<>();
        Map<Integer, Long> unitsInRunningBuys = new HashMap<>();
        Map<Integer, Long> unitsInGeSlots = new HashMap<>();
        // the latest buy fill per item, so a sell offer's stop-loss check only trusts prices from after the buy
        Map<Integer, Long> lastBuyFillByItem = new HashMap<>();
        Map<Integer, Long> firstBuyFillByItem = new HashMap<>();
        for (Holding h : trackedHoldings) {
            lastBuyFillByItem.put(h.itemId, h.lastBuyFillSec);
            firstBuyFillByItem.put(h.itemId, h.firstBuyFillSec);
        }
        for (int i = 0; i < totalSlots; i++) {
            Offer o = i < offers.size() ? offers.get(i) : null;
            if (o == null || o.getStatus() == OfferStatus.EMPTY) {
                slots.add(Slot.empty());
                continue;
            }
            boolean buy = o.getStatus() == OfferStatus.BUY;
            long filled = o.getAmountTraded();
            if (buy && o.isActive()) {
                // gp the GE holds for the part of the buy that has not filled yet
                lockedInBuys += Math.max(0L, (long) o.getAmountTotal() - filled) * o.getPrice();
            }
            // a cancelled offer is not waiting to fill: its quantity is what it did fill
            long quantity = o.isActive() ? o.getAmountTotal() : filled;
            // units the GE itself holds for the player: bought units until collected, the unsold rest of a sell
            unitsInGeSlots.merge(o.getItemId(), buy ? filled : Math.max(0L, (long) o.getAmountTotal() - filled), Long::sum);
            if (!buy) {
                // units still inside a sell offer are not in the bag: the unsold rest of an active sell, and of a
                // cancelled one (a finished sell has none left), both held by the GE until collected
                unitsInSellOffers.merge(o.getItemId(), Math.max(0L, (long) o.getAmountTotal() - filled), Long::sum);
            }
            if (buy && o.isActive() && slotsWithUncollected != null && slotsWithUncollected.contains(i)) {
                long waiting = uncollectedUnitsBySlot != null && uncollectedUnitsBySlot.containsKey(i)
                        ? uncollectedUnitsBySlot.get(i) : filled;
                unitsInRunningBuys.merge(o.getItemId(), Math.max(0L, Math.min(waiting, filled)), Long::sum);
            }
            SavedOffer saved = savedOffers != null && i < savedOffers.size() ? savedOffers.get(i) : null;
            long placed = saved != null && saved.getPlacedTimeSec() > 0 ? saved.getPlacedTimeSec() : nowSec;
            double expected = saved != null && saved.getExpectedFillHours() > 0 ? saved.getExpectedFillHours() : 0.0;
            if (expected <= 0) {
                ItemMarket m = market.get(o.getItemId());
                expected = m == null ? 0.0 : ItemEvaluator.fillHours(m, buy, quantity);
                if (expected <= 0) {
                    expected = Double.MAX_VALUE; // unknown: never ask to re-price
                }
            }
            // BOUGHT, SOLD, CANCELLED_BUY and CANCELLED_SELL are the not-active states: the offer is over, and a
            // finished offer always has something waiting in the slot until it is collected (the slot then goes
            // EMPTY). So "has uncollected" comes from the live offer too, never only from the tracked memory,
            // which a restart or a login wipes.
            boolean hasUncollected = !o.isActive() || (slotsWithUncollected != null && slotsWithUncollected.contains(i));
            slots.add(Slot.offer(o.getItemId(), buy, o.getPrice(), quantity, filled, placed, expected,
                    hasUncollected, !o.isActive(),
                    saved != null ? saved.getLastFillTimeSec() : 0L)
                    .withIndex(i)
                    .withLastBuyFillSec(buy ? 0L : lastBuyFillByItem.getOrDefault(o.getItemId(), 0L))
                    .withFirstBuyFillSec(buy ? 0L : firstBuyFillByItem.getOrDefault(o.getItemId(), 0L))
                    .withAvgBuyPrice(buy || avgBuyByItem == null ? null : avgBuyByItem.get(o.getItemId())));
        }

        List<Holding> held = new ArrayList<>();
        long heldValue = 0L;
        for (Holding h : trackedHoldings) {
            // what the player can have is what is on them, in the bank, or in the GE; anything tracked beyond that was
            // used, alched or traded away outside the GE
            long owned = h.quantity;
            boolean unverified = false;
            if (carriedUnits != null) {
                long carried = carriedUnits.getOrDefault(h.itemId, 0L);
                owned = Math.min(owned, carried + unitsInGeSlots.getOrDefault(h.itemId, 0L));
                // bank not seen: an item missing from the inventory may well be in the bank, or gone; do not sell it
                unverified = !bankSeen && owned < h.quantity && carried <= 0;
            }
            heldValue += Math.max(0L, owned) * h.buyPrice;
            if (unverified) {
                continue;
            }
            long left = owned - unitsInSellOffers.getOrDefault(h.itemId, 0L)
                    - unitsInRunningBuys.getOrDefault(h.itemId, 0L);
            if (left > 0) {
                held.add(new Holding(h.itemId, left, h.buyPrice, h.lastBuyFillSec, h.firstBuyFillSec));
            }
        }
        return new Account(cash, slots, held, buyLimitUsage, reservedSlots, totalSlots, uncollectedCoins,
                countedBankCoins, cash + lockedInBuys + heldValue);
    }

    /**
     * Inventory count plus bank count for each held item, or null without a status. When the bank was never seen this
     * session the count is the inventory alone. The bank count is the last one seen: the bank state keeps its items
     * once it has loaded, until the account changes.
     */
    static Map<Integer, Long> carriedUnits(AccountStatus status, Collection<Holding> held) {
        if (status == null) {
            return null;
        }
        boolean bankSeen = bankSeen(status);
        Map<Integer, Long> out = new HashMap<>();
        for (Holding h : held) {
            long inInventory = status.getInventory() == null ? 0L : status.getInventory().getTotalAmount(h.itemId);
            long inBank = bankSeen ? Math.max(0, status.getBankInventory().getOrDefault(h.itemId, 0)) : 0L;
            out.put(h.itemId, inInventory + inBank);
        }
        return out;
    }

    /** Engine suggestion to the UI's suggestion. See the mapping notes in the method for each type. */
    static Suggestion toModelSuggestion(com.flipassistant.engine.Suggestion s, List<Slot> slots, PriceStore store,
                                        int id, long nowSec) {
        return toModelSuggestion(s, slots, store, id, nowSec, Collections.<Integer, Long>emptyMap());
    }

    /**
     * Same, with the average buy price per item (for the projected profit of a sell and the realised profit of a
     * collect). The card's profit line is set for every type that can show one, and left null when it cannot be known.
     */
    static Suggestion toModelSuggestion(com.flipassistant.engine.Suggestion s, List<Slot> slots, PriceStore store,
                                        int id, long nowSec, Map<Integer, Long> avgBuyByItem) {
        return toModelSuggestion(s, slots, store, id, nowSec, avgBuyByItem, 0L);
    }

    /**
     * Same, and the gp a BUY needs withdrawn from the bank first (0 = none; see {@link #withdrawGp}). The BUY stays a
     * BUY with its item, price and quantity; only its message gains "Withdraw N gp from bank first".
     */
    static Suggestion toModelSuggestion(com.flipassistant.engine.Suggestion s, List<Slot> slots, PriceStore store,
                                        int id, long nowSec, Map<Integer, Long> avgBuyByItem, long withdrawGp) {
        Suggestion out = new Suggestion();
        out.setId(id);
        out.setTimeIssued(Instant.ofEpochSecond(nowSec));
        out.setHold(false);
        out.setBankItems(new HashMap<>());
        out.setGraphData(null);
        out.setExpectedProfit((double) s.expectedProfit);
        out.setExpectedDuration(s.expectedCycleHours * 3600.0); // the UI reads expectedDuration in seconds
        // BUY keeps the engine's own figure; the other types are projected below
        if (s.type != com.flipassistant.engine.SuggestionType.BUY) {
            Double profit = projectedProfit(s, slots, store, avgBuyByItem);
            out.setExpectedProfit(profit);
            boolean timed = profit != null && s.expectedCycleHours > 0 && s.expectedCycleHours < Double.MAX_VALUE / 3600.0
                    && (s.type == com.flipassistant.engine.SuggestionType.SELL
                    || s.type == com.flipassistant.engine.SuggestionType.MODIFY);
            out.setExpectedDuration(timed ? s.expectedCycleHours * 3600.0 : null);
        }
        out.setMessage(messageFor(s.reason));
        if (s.warning != null) {
            out.setMessage(out.getMessage() + "<br>" + s.warning);
        }
        if (withdrawGp > 0 && s.type == com.flipassistant.engine.SuggestionType.BUY) {
            out.setWithdrawGp(withdrawGp);
            out.setMessage(out.getMessage() + " — " + withdrawMessage(withdrawGp));
        }

        int box;
        switch (s.type) {
            case BUY:
            case SELL:
                out.setType(s.type == com.flipassistant.engine.SuggestionType.BUY ? SuggestionType.BUY : SuggestionType.SELL);
                out.setBoxId(firstEmptySlot(slots));
                fillItem(out, s, store);
                fillChipsAndTarget(out, s, store);
                break;
            case MODIFY:
                box = findSlot(slots, s);
                out.setType(box >= 0 && !slots.get(box).buy ? SuggestionType.MODIFY_SELL : SuggestionType.MODIFY_BUY);
                out.setBoxId(box);
                fillItem(out, s, store);
                fillChipsAndTarget(out, s, store);
                break;
            case ABORT:
                out.setType(SuggestionType.ABORT);
                out.setBoxId(findSlot(slots, s));
                fillItem(out, s, store);
                fillChipsAndTarget(out, s, store);
                break;
            case COLLECT:
                // The UI has no COLLECT type: it works out "Collect items" itself. A WAIT with the slot
                // in boxId and a message is the closest fit.
                box = findSlot(slots, s);
                out.setType(SuggestionType.WAIT);
                out.setBoxId(box);
                out.setCollectNeeded(true);
                out.setItemId(0);
                out.setName("");
                out.setPrice(0);
                out.setQuantity(0);
                out.setMessage(collectMessage(s, box));
                break;
            default:
                out.setType(SuggestionType.WAIT);
                out.setBoxId(-1);
                out.setItemId(0);
                out.setName("");
                out.setPrice(0);
                out.setQuantity(0);
                out.setExpectedProfit(null);
                out.setExpectedDuration(null);
                break;
        }
        return out;
    }

    /**
     * The profit line of a card, in gp, or null when it cannot be known.
     * SELL and MODIFY of a sell: (price - average buy) x quantity - tax x quantity; null without a known buy price.
     * MODIFY of a buy: the engine's margin at the new price times the remaining quantity.
     * ABORT: the loss if the unfilled part of the buy were kept (selling at the current sell price), only when negative.
     * COLLECT: the realised profit of the finished sell offers waiting to be collected.
     */
    static Double projectedProfit(com.flipassistant.engine.Suggestion s, List<Slot> slots, PriceStore store,
                                  Map<Integer, Long> avgBuyByItem) {
        switch (s.type) {
            case SELL:
                return sellProfit(s.itemId, s.price, s.quantity, avgBuyByItem);
            case MODIFY: {
                int box = findSlot(slots, s);
                if (box >= 0 && slots.get(box).buy) {
                    return (double) s.expectedProfit;
                }
                return sellProfit(s.itemId, s.price, s.quantity, avgBuyByItem);
            }
            case ABORT: {
                if (s.horizon == null) {
                    return null;
                }
                Long sell = ItemEvaluator.sellPrice(toItemMarket(store, s.itemId), s.horizon);
                if (sell == null) {
                    return null;
                }
                long loss = (sell - GeTax.tax(sell, s.itemId) - s.price) * s.quantity;
                return loss < 0 ? (double) loss : null;
            }
            case COLLECT: {
                long total = 0;
                boolean any = false;
                for (Slot slot : slots) {
                    if (slot.empty || slot.buy || !slot.finished || !slot.hasUncollected || slot.filledQuantity <= 0) {
                        continue;
                    }
                    Double p = sellProfit(slot.itemId, slot.price, slot.filledQuantity, avgBuyByItem);
                    if (p != null) {
                        total += p.longValue();
                        any = true;
                    }
                }
                return any ? (double) total : null;
            }
            default:
                return null;
        }
    }

    /** (price - average buy) x quantity - tax x quantity; null when no buy price is known for the item. */
    static Double sellProfit(int itemId, long price, long quantity, Map<Integer, Long> avgBuyByItem) {
        Long avgBuy = avgBuyByItem == null ? null : avgBuyByItem.get(itemId);
        if (avgBuy == null || avgBuy <= 0) {
            return null;
        }
        return (double) ((price - avgBuy) * quantity - GeTax.tax(price, itemId) * quantity);
    }

    private static void fillItem(Suggestion out, com.flipassistant.engine.Suggestion s, PriceStore store) {
        out.setItemId(s.itemId);
        out.setPrice(s.price);
        out.setQuantity((int) Math.min(Integer.MAX_VALUE, s.quantity));
        PriceStore.ItemMapping mapping = store.getMapping(s.itemId);
        out.setName(mapping != null && mapping.name != null ? mapping.name : "Item " + s.itemId);
    }

    /**
     * The horizon and confidence for the side panel chips, and the price the flip is expected to sell at.
     * A buy's sell price is the engine's sell price for the same horizon (the one the candidate was ranked with);
     * a sell's is its own price.
     */
    private static void fillChipsAndTarget(Suggestion out, com.flipassistant.engine.Suggestion s, PriceStore store) {
        out.setHorizon(s.horizon);
        out.setConfidence(s.confidence);
        if (s.type == com.flipassistant.engine.SuggestionType.SELL) {
            out.setTargetSellPrice(s.price);
        } else if (s.horizon != null && out.isBuySuggestion()) {
            Long sell = ItemEvaluator.sellPrice(toItemMarket(store, s.itemId), s.horizon);
            out.setTargetSellPrice(sell == null ? 0 : sell);
        } else if (out.isSellSuggestion()) {
            out.setTargetSellPrice(s.price);
        }
    }

    /**
     * The Next up rows: the first n candidates that are not the current suggestion's item. The candidates are
     * already in engine rank order (best first); every one passes the engine's filters.
     */
    static List<NextUpEntry> nextUpEntries(List<Candidate> ranked, com.flipassistant.engine.Suggestion current,
                                           Horizon horizon, PriceStore store, int n) {
        List<NextUpEntry> out = new ArrayList<>();
        for (Candidate c : ranked) {
            if (out.size() >= n) {
                break;
            }
            if (current != null && current.itemId > 0 && c.itemId == current.itemId) {
                continue;
            }
            PriceStore.ItemMapping mapping = store.getMapping(c.itemId);
            String name = mapping != null && mapping.name != null ? mapping.name : "Item " + c.itemId;
            out.add(new NextUpEntry(c.itemId, name, c.quantity, c.buyPrice, c.netMargin * c.quantity, c.cycleHours,
                    c.confidence, horizon));
        }
        return Collections.unmodifiableList(out);
    }

    private static int firstEmptySlot(List<Slot> slots) {
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).empty) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The slot an ABORT, MODIFY or COLLECT is about: the first non-empty slot with the item that fits
     * (an active buy for ABORT, an active offer at another price for MODIFY, an uncollected one for COLLECT).
     */
    private static int findSlot(List<Slot> slots, com.flipassistant.engine.Suggestion s) {
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            if (slot.empty || slot.itemId != s.itemId) {
                continue;
            }
            switch (s.type) {
                case ABORT:
                    if (slot.buy && slot.isActive()) {
                        return i;
                    }
                    break;
                case MODIFY:
                    if (slot.isActive() && slot.price != s.price) {
                        return i;
                    }
                    break;
                case COLLECT:
                    if (slot.finished && slot.hasUncollected) {
                        return i;
                    }
                    break;
                default:
                    break;
            }
        }
        for (int i = 0; i < slots.size(); i++) {
            if (!slots.get(i).empty && slots.get(i).itemId == s.itemId) {
                return i;
            }
        }
        return -1;
    }

    /** What to tell the player for a COLLECT: which slot, and why it comes before placing a new offer. */
    static String collectMessage(com.flipassistant.engine.Suggestion s, int box) {
        String slot = box >= 0 ? "slot " + (box + 1) : "your finished offer";
        switch (s.reason) {
            case COLLECT_FREE_SLOT:
                return "Collect " + slot + " first to free a slot";
            case COLLECT_FOR_SELL:
                return "Collect " + slot + " first: the items to sell are in it";
            case COLLECT_FOR_FUNDS:
                return "Collect " + java.text.NumberFormat.getIntegerInstance(java.util.Locale.ENGLISH).format(s.collectGp)
                        + " gp first to fund the buy";
            default:
                return "Collect your finished offer" + (box >= 0 ? " in slot " + (box + 1) : "");
        }
    }

    static String messageFor(ReasonCode reason) {
        if (reason == null) {
            return "";
        }
        switch (reason) {
            case COLLECT_READY:
                return "Collect your finished offer";
            case COLLECT_FREE_SLOT:
                return "Collect first to free a slot";
            case COLLECT_FOR_SELL:
                return "Collect first: the items to sell are waiting";
            case COLLECT_FOR_FUNDS:
                return "Collect first to fund the buy";
            case STOP_LOSS:
                return "Price dropped: selling to cut the loss";
            case HOLD_FOR_BREAK_EVEN:
                return "Holding for break-even: listed at the lowest price that covers your cost";
            case CUT_LOSS_DEEP_DROP:
                return "Cut loss: the price fell too far to wait";
            case CUT_LOSS_WINDOW_OVER:
                return "Cut loss: waited long enough for a recovery";
            case ABORT_FAILS_FILTERS:
                return "No longer a good flip: cancel this buy";
            case OFFER_WAITING_TOO_LONG:
                return "Offer is taking too long: re-price it";
            case SELL_HELD:
                return "Sell what you bought";
            case BEST_CANDIDATE:
                return "Best flip right now";
            case WAIT_NO_FREE_SLOT:
                return "All slots busy — waiting for offers to fill";
            case WAIT_SELL_ONLY:
                return "Sell-only mode: nothing to sell";
            case NOTHING_TO_DO:
                return "Nothing worth flipping right now";
            default:
                return reason.name().toLowerCase().replace('_', ' ');
        }
    }

    /** ItemPrice from the engine's Quick prices, or null when the item has no buy or sell price. */
    static ItemPrice itemPrice(ItemMarket m, String message) {
        Long buy = ItemEvaluator.buyPrice(m, Horizon.QUICK);
        Long sell = ItemEvaluator.sellPrice(m, Horizon.QUICK);
        if (buy == null || sell == null) {
            return null;
        }
        return new ItemPrice(sell, buy, message, null);
    }

    /**
     * Graph data from Wiki timeseries. The 1h series keeps only completed hours (the current hour comes from the
     * 5m series, which is how the graph's volume bars are built). Prediction arrays are left empty.
     * Returns null when there is no completed 1h bucket to draw from.
     */
    static Data buildGraphData(int itemId, String name, PriceStore.Latest latest,
                               List<WikiPriceClient.TimeseriesPoint> fiveMin,
                               List<WikiPriceClient.TimeseriesPoint> oneHour,
                               long buyPrice, long sellPrice, long nowSec) {
        List<WikiPriceClient.TimeseriesPoint> five = sorted(fiveMin, Long.MIN_VALUE, Long.MAX_VALUE);
        List<WikiPriceClient.TimeseriesPoint> hour = sorted(oneHour, Long.MIN_VALUE, nowSec - HOUR_SECONDS);
        if (hour.isEmpty()) {
            return null;
        }
        Data d = new Data();
        d.itemId = itemId;
        d.name = name;
        d.buyPrice = buyPrice;
        d.sellPrice = sellPrice;

        d.low1hTimes = times(hour, false);
        d.low1hPrices = prices(hour, false);
        d.high1hTimes = times(hour, true);
        d.high1hPrices = prices(hour, true);
        d.low5mTimes = times(five, false);
        d.low5mPrices = prices(five, false);
        d.high5mTimes = times(five, true);
        d.high5mPrices = prices(five, true);

        boolean hasLow = latest != null && latest.low != null && latest.lowTime != null;
        boolean hasHigh = latest != null && latest.high != null && latest.highTime != null;
        d.lowLatestTimes = hasLow ? new int[]{(int) (long) latest.lowTime} : new int[0];
        d.lowLatestPrices = hasLow ? new long[]{latest.low} : new long[0];
        d.highLatestTimes = hasHigh ? new int[]{(int) (long) latest.highTime} : new int[0];
        d.highLatestPrices = hasHigh ? new long[]{latest.high} : new long[0];

        d.volume1hTimes = new int[hour.size()];
        d.volume1hLows = new int[hour.size()];
        d.volume1hHighs = new int[hour.size()];
        double daily = 0;
        for (int i = 0; i < hour.size(); i++) {
            WikiPriceClient.TimeseriesPoint p = hour.get(i);
            d.volume1hTimes[i] = (int) p.timestamp;
            d.volume1hLows[i] = p.lowPriceVolume;
            d.volume1hHighs[i] = p.highPriceVolume;
            if (p.timestamp >= nowSec - DAY_SECONDS) {
                daily += (double) p.lowPriceVolume + p.highPriceVolume;
            }
        }
        d.dailyVolume = daily;
        d.volume5mTimes = new int[five.size()];
        d.volume5mLows = new int[five.size()];
        d.volume5mHighs = new int[five.size()];
        for (int i = 0; i < five.size(); i++) {
            WikiPriceClient.TimeseriesPoint p = five.get(i);
            d.volume5mTimes[i] = (int) p.timestamp;
            d.volume5mLows[i] = p.lowPriceVolume;
            d.volume5mHighs[i] = p.highPriceVolume;
        }
        d.clearPredictionData();
        return d;
    }

    private static List<WikiPriceClient.TimeseriesPoint> sorted(List<WikiPriceClient.TimeseriesPoint> points,
                                                                long minTs, long maxTs) {
        List<WikiPriceClient.TimeseriesPoint> out = new ArrayList<>();
        if (points != null) {
            for (WikiPriceClient.TimeseriesPoint p : points) {
                if (p.timestamp >= minTs && p.timestamp <= maxTs) {
                    out.add(p);
                }
            }
        }
        out.sort(Comparator.comparingLong(p -> p.timestamp));
        return out;
    }

    private static int[] times(List<WikiPriceClient.TimeseriesPoint> points, boolean high) {
        int n = 0;
        for (WikiPriceClient.TimeseriesPoint p : points) {
            if ((high ? p.avgHighPrice : p.avgLowPrice) != null) {
                n++;
            }
        }
        int[] out = new int[n];
        int i = 0;
        for (WikiPriceClient.TimeseriesPoint p : points) {
            if ((high ? p.avgHighPrice : p.avgLowPrice) != null) {
                out[i++] = (int) p.timestamp;
            }
        }
        return out;
    }

    private static long[] prices(List<WikiPriceClient.TimeseriesPoint> points, boolean high) {
        List<Long> list = new ArrayList<>();
        for (WikiPriceClient.TimeseriesPoint p : points) {
            Integer v = high ? p.avgHighPrice : p.avgLowPrice;
            if (v != null) {
                list.add(v.longValue());
            }
        }
        long[] out = new long[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = list.get(i);
        }
        return out;
    }
}
