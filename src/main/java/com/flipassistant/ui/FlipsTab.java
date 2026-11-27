package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.local.EngineAdapter;
import com.flipassistant.model.*;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.*;
import java.awt.*;
import java.util.concurrent.ScheduledExecutorService;

/**
 * The Flips tab (mockup layout A): the suggestion card with its chips and buttons, the GE slot strip, then Next up.
 * The timeframe and risk controls of the card sit below them.
 */
@Singleton
public class FlipsTab extends JPanel implements Scrollable {

    private final EngineAdapter engineAdapter;
    private final OfferManager offerManager;
    private final ScheduledExecutorService executorService;
    private final NextUpPanel nextUp = new NextUpPanel();
    private final GeSlotStrip slotStrip;

    @Inject
    public FlipsTab(SuggestionPanel suggestionPanel,
                    ControlPanel controlPanel,
                    EngineAdapter engineAdapter,
                    OfferManager offerManager,
                    StatsPanelV2 statsPanel,
                    FlipAssistantConfig config,
                    ScheduledExecutorService executorService,
                    ItemManager itemManager,
                    FlipManager flipManager) {
        this.engineAdapter = engineAdapter;
        this.offerManager = offerManager;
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

        // the GE slot strip
        column.add(slotStrip);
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
        offerManager.setSlotOfferListener((slot, offer, name) ->
                SwingUtilities.invokeLater(() -> slotStrip.onOffer(slot, offer, name)));
        // start from the offers already told (a plugin re-enabled while logged in)
        seedSlotStrip(slotStrip, offerManager.snapshotSlotOffers(), offerManager.snapshotSlotNames());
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
        nextUp.setEntries(engineAdapter.getNextUp());
    }
}
