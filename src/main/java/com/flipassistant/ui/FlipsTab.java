package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.local.EngineAdapter;
import com.flipassistant.log.SuggestionLogger;
import com.flipassistant.model.FlipManager;
import com.flipassistant.model.ItemPrice;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.OfferManager;
import com.flipassistant.model.OsrsLoginManager;
import com.flipassistant.model.Suggestion;
import com.flipassistant.ui.graph.DataManager;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.BoxLayout;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Rectangle;
import java.awt.Dimension;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The Flips tab (mockup layout A): the suggestion card with its chips and buttons, the price graph, then Next up.
 * The timeframe and risk controls of the card sit below them.
 *
 * <p>The graph follows the current suggestion's item. While the player has an item open in the Grand Exchange
 * offer screen it follows that item instead, with no suggested-price lines (they belong to the suggestion).
 * The price data loads from the Wiki off the Swing and client threads; a late answer for an item the graph has
 * moved on from is dropped.
 */
@Slf4j
@Singleton
public class FlipsTab extends JPanel implements Scrollable {

    /** Reload the same item's data when it is older than this (the Wiki 5m series moves every 5 minutes). */
    static final long RELOAD_AFTER_SECONDS = 5 * 60;
    /** After a failed load, try again no sooner than this (suggestions refresh every few seconds). */
    static final long RETRY_AFTER_SECONDS = 60;

    private final EngineAdapter engineAdapter;
    private final OfferManager offerManager;
    private final SuggestionLogger suggestionLogger;
    private final OsrsLoginManager osrsLoginManager;
    private final ScheduledExecutorService executorService;
    private final SidePanelGraph graph = new SidePanelGraph();
    private final NextUpPanel nextUp = new NextUpPanel();
    private final GeSlotStrip slotStrip;

    // Swing thread only
    private Suggestion suggestion;
    private int viewedItemId = -1;
    private int shownItemId = -1;
    private long shownAtSec;
    private DataManager shownData;
    private boolean loading;
    private long failedAtSec;
    private final AtomicLong loadGeneration = new AtomicLong();

    @Inject
    public FlipsTab(SuggestionPanel suggestionPanel,
                    ControlPanel controlPanel,
                    EngineAdapter engineAdapter,
                    OfferManager offerManager,
                    StatsPanelV2 statsPanel,
                    FlipAssistantConfig config,
                    SuggestionLogger suggestionLogger,
                    OsrsLoginManager osrsLoginManager,
                    ScheduledExecutorService executorService,
                    ItemManager itemManager,
                    FlipManager flipManager) {
        this.engineAdapter = engineAdapter;
        this.offerManager = offerManager;
        this.suggestionLogger = suggestionLogger;
        this.osrsLoginManager = osrsLoginManager;
        this.executorService = executorService;
        this.slotStrip = new GeSlotStrip(itemManager::getImage);

        setLayout(new BorderLayout());
        setBackground(ColorScheme.DARK_GRAY_COLOR);

        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setBackground(ColorScheme.DARK_GRAY_COLOR);

        // the card
        column.add(suggestionPanel);
        column.add(gap(6));

        // the GE slot strip, then the graph
        column.add(slotStrip);
        column.add(gap(2));
        graph.showMessage(null, "Waiting for a suggestion");
        column.add(graph);
        column.add(gap(2));

        // Next up
        column.add(nextUp);
        column.add(gap(6));

        // the timeframe and risk controls (the original plugin's), kept because the horizon comes from them
        column.add(controlPanel);
        column.add(gap(6));

        // the compact session summary; the Profit log tab holds the full log and the session reset
        SessionSummaryPanel sessionSummary = new SessionSummaryPanel(config);
        column.add(sessionSummary);
        column.add(gap(6));

        // the player's flips, newest first; it reloads whenever the Profit log refreshes (the same trigger)
        FlipsListPanel flipsList = new FlipsListPanel(flipManager, executorService);
        column.add(flipsList);
        statsPanel.setSessionSummaryListener(summary -> {
            sessionSummary.setSummary(summary);
            flipsList.reload();
        });

        add(column, BorderLayout.NORTH);

        suggestionPanel.setSuggestionListener(s -> onSuggestion(s));
        offerManager.setViewedSlotItemListener(itemId ->
                SwingUtilities.invokeLater(() -> onViewedItemChanged(itemId)));
        offerManager.setSlotOfferListener((slot, offer, name) ->
                SwingUtilities.invokeLater(() -> slotStrip.onOffer(slot, offer, name)));
        // start from the offers already told (a plugin re-enabled while logged in), before the selection listener exists
        seedSlotStrip(slotStrip, offerManager.snapshotSlotOffers(), offerManager.snapshotSlotNames());
        slotStrip.setSelectionListener(this::updateGraph);
    }

    /** Re-reads the last offer told for each GE slot into the slot strip (for example on login). Swing thread. */
    public void seedSlotStrip() {
        seedSlotStrip(slotStrip, offerManager.snapshotSlotOffers(), offerManager.snapshotSlotNames());
    }

    /** Puts each told offer (null = none told yet) into the strip. */
    static void seedSlotStrip(GeSlotStrip strip, Offer[] offers, String[] names) {
        for (int slot = 0; slot < offers.length; slot++) {
            if (offers[slot] != null) {
                strip.onOffer(slot, offers[slot], names != null && slot < names.length ? names[slot] : null);
            }
        }
    }

    private static java.awt.Component gap(int height) {
        return javax.swing.Box.createRigidArea(new Dimension(MainPanel.CONTENT_WIDTH, height));
    }

    // ---------------------------------------------------------------- scrolling: as wide as the panel, as tall as needed

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 16;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return Math.max(16, visibleRect.height - 16);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    // ---------------------------------------------------------------- inputs (Swing thread)

    private void onSuggestion(Suggestion s) {
        suggestion = s != null && !s.isWaitSuggestion() && s.getItemId() > 0 ? s : null;
        nextUp.setEntries(engineAdapter.getNextUp());
        updateGraph();
    }

    private void onViewedItemChanged(int itemId) {
        viewedItemId = itemId > 0 ? itemId : -1;
        updateGraph();
    }

    // ---------------------------------------------------------------- graph following

    /**
     * The item the graph should show right now: the pinned GE slot's item, else the one open in the GE offer
     * screen, else the suggestion's, else none.
     */
    static int itemToShow(int pinnedItemId, int viewedItemId, Suggestion suggestion) {
        if (pinnedItemId > 0) {
            return pinnedItemId;
        }
        return itemToShow(viewedItemId, suggestion);
    }

    /** The item open in the GE offer screen, else the suggestion's, else none. */
    static int itemToShow(int viewedItemId, Suggestion suggestion) {
        if (viewedItemId > 0) {
            return viewedItemId;
        }
        return suggestion == null ? -1 : suggestion.getItemId();
    }

    private void updateGraph() {
        Offer pinned = slotStrip.getPinnedOffer();
        int itemId = itemToShow(pinned == null ? -1 : pinned.getItemId(), viewedItemId, suggestion);
        if (itemId <= 0) {
            if (shownData != null) {
                // nothing to follow right now (a wait suggestion, say): keep the last graph, without price lines
                graph.setLines(0, 0);
                return;
            }
            loadGeneration.incrementAndGet();
            loading = false;
            shownItemId = -1;
            shownData = null;
            graph.showMessage(null, "Waiting for a suggestion");
            return;
        }
        // the dashed lines belong to the suggestion, so only draw them while its own item is shown
        // (a pinned GE slot shows its own offer price instead)
        boolean forSuggestion = pinned == null && suggestion != null && suggestion.getItemId() == itemId;
        long buy = forSuggestion && suggestion.isBuySuggestion() ? suggestion.getPrice() : 0;
        long sell = forSuggestion ? suggestion.getTargetSellPrice() : 0;
        long now = Instant.now().getEpochSecond();

        if (itemId == shownItemId && shownData != null) {
            graph.setLines(buy, sell);
            applyOfferLine(pinned);
            if (!loading && now - shownAtSec >= RELOAD_AFTER_SECONDS) {
                load(itemId, nameOf(itemId), false);
            }
            return;
        }
        if (itemId == shownItemId) {
            // still loading, or the last load failed: retry only after a pause
            if (!loading && now - failedAtSec >= RETRY_AFTER_SECONDS) {
                graph.showMessage(nameOf(itemId), "Loading price data...");
                load(itemId, nameOf(itemId), true);
            }
            return;
        }
        shownItemId = itemId;
        shownData = null;
        graph.showMessage(nameOf(itemId), "Loading price data...");
        load(itemId, nameOf(itemId), true);
    }

    /** Draws the pinned slot's offer price (or clears the line when nothing is pinned). */
    private void applyOfferLine(Offer pinned) {
        if (pinned == null) {
            graph.setOfferLine(null, false);
        } else {
            graph.setOfferLine(pinned.getPrice(), pinned.getStatus() == OfferStatus.BUY,
                    pinned.getAmountTotal(), pinned.getAmountTraded());
        }
    }

    private String nameOf(int itemId) {
        Offer pinned = slotStrip.getPinnedOffer();
        if (pinned != null && pinned.getItemId() == itemId && slotStrip.getPinnedName() != null) {
            return slotStrip.getPinnedName();
        }
        return suggestion != null && suggestion.getItemId() == itemId ? suggestion.getName() : null;
    }

    /**
     * Feeds the graph the player's own trades. Reads the suggestion log file on the executor (never on the Swing or
     * client thread) and hands the lines to the graph on the Swing thread. Called whenever the graph loads, so a
     * fill or completed offer shows up at the next reload (an item change, or the 5 minute refresh).
     */
    private void refreshOwnTrades() {
        Long accountHash = osrsLoginManager.getAccountHash();
        if (accountHash == null || !com.flipassistant.local.LocalTradeTracker.isUsableAccount(accountHash)) {
            return;
        }
        executorService.submit(() -> {
            try {
                List<String> lines = suggestionLogger.readLogLines(accountHash);
                SwingUtilities.invokeLater(() -> graph.setOwnTradeLogLines(lines));
            } catch (RuntimeException e) {
                log.warn("could not read the suggestion log for the graph", e);
            }
        });
    }

    private void load(int itemId, String fallbackName, boolean showErrors) {
        final long generation = loadGeneration.incrementAndGet();
        loading = true;
        refreshOwnTrades();
        // the Wiki calls run on the injected OkHttp client's threads; the answer comes back on one of them
        engineAdapter.fetchItemPriceWithGraph(itemId, (ItemPrice price) -> SwingUtilities.invokeLater(() -> {
            if (generation != loadGeneration.get() || itemId != shownItemId) {
                return; // the graph moved on to another item
            }
            loading = false;
            try {
                String error = price == null ? "" : price.getMessage();
                if (price == null || price.getGraphData() == null || (error != null && !error.isEmpty())) {
                    failedAtSec = Instant.now().getEpochSecond();
                    if (showErrors || shownData == null) {
                        graph.showMessage(fallbackName, error == null || error.isEmpty() ? "No price data for this item yet." : error);
                    }
                    return;
                }
                DataManager dm = new DataManager(price.getGraphData());
                String name = price.getGraphData().name != null ? price.getGraphData().name : fallbackName;
                shownData = dm;
                shownAtSec = Instant.now().getEpochSecond();
                // the lines may have changed while loading: read them again from the current suggestion
                Offer pinned = slotStrip.getPinnedOffer();
                boolean forSuggestion = pinned == null && suggestion != null && suggestion.getItemId() == itemId;
                graph.showGraph(name, dm,
                        forSuggestion && suggestion.isBuySuggestion() ? suggestion.getPrice() : 0,
                        forSuggestion ? suggestion.getTargetSellPrice() : 0);
                applyOfferLine(pinned);
            } catch (RuntimeException e) {
                log.warn("could not draw the price graph for item {}", itemId, e);
                failedAtSec = Instant.now().getEpochSecond();
                graph.showMessage(fallbackName, "Could not draw the price graph.");
            }
        }));
    }
}
