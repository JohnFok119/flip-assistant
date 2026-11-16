package com.flipassistant.controller;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.local.EngineAdapter;
import com.flipassistant.local.SkipAction;
import com.flipassistant.log.SuggestionLogger;
import com.flipassistant.model.*;
import com.flipassistant.ui.*;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.*;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageBuilder;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.time.Instant;


@Slf4j
@Getter
@Setter
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class SuggestionController {

    // dependencies
    private final PausedManager pausedManager;
    private final Client client;
    private final OsrsLoginManager osrsLoginManager;
    private final HighlightController highlightController;
    private final GrandExchange grandExchange;
    private final Notifier notifier;
    private final OfferManager offerManager;
    private final ClientThread clientThread;
    private final FlipAssistantConfig config;
    private final SuggestionManager suggestionManager;
    private final AccountStatusManager accountStatusManager;
    private final GrandExchangeUncollectedManager uncollectedManager;
    private final GePreviousSearch gePreviousSearch;
    private final EngineAdapter engineAdapter;
    private final SuggestionLogger suggestionLogger;


    private MainPanel mainPanel;
    private FlipAssistantSidePanel sidePanel;
    private SuggestionPanel suggestionPanel;

    public void skipSuggestion() {
        Suggestion current = suggestionManager.getSuggestion();
        long nowSec = Instant.now().getEpochSecond();
        // record the skip before the skip flag asks for a new suggestion, so the new one already leaves it out
        SkipAction.recordSkip(current, nowSec, engineAdapter::skip);
        if (accountStatusManager.skipCurrentSuggestion()) {
            suggestionLogger.logSkip(osrsLoginManager.getAccountHash(), nowSec);
            if (suggestionPanel != null) {
                suggestionPanel.refresh();
            }
        }
    }

    public void togglePause() {
        if (pausedManager.isPaused()) {
            pausedManager.setPaused(false);
            suggestionManager.setSuggestionNeeded(true);
            suggestionPanel.refresh();
        } else {
            pausedManager.setPaused(true);
            highlightController.removeAll();
            suggestionPanel.refresh();
        }
    }

    void onGameTick() {
        if(suggestionManager.isSuggestionRequestInProgress() || suggestionManager.isGraphDataReadingInProgress()) {
            return;
        }
        // There is a race condition when the collect button is hit at the same time as offers fill.
        // In such a case we can end up with the uncollectedManager falsely thinking there is items to collect.
        // We identify if this has happened here by checking if the collect button is actually visible.
        if(isUncollectedOutOfSync()) {
            log.warn("uncollected is out of sync, it thinks there are items to collect but the GE is open and the Collect button not visible");
            uncollectedManager.clearAllUncollected(osrsLoginManager.getAccountHash());
            suggestionManager.setSuggestionNeeded(true);
        }
        // on initial login the state of the GE offers isn't correct we need to wait a couple ticks before requesting a suggestion
        if (osrsLoginManager.hasJustLoggedIn()) {
            return;
        }
        if (shouldFetchNewSuggestion()) {
            fetchLocalSuggestion();
        }
    }

    private boolean shouldFetchNewSuggestion() {
        if (client.getTickCount() < suggestionManager.suggestionsDelayedUntil) {
            return false;
        }
        Suggestion p = suggestionManager.getSuggestion();
        if(grandExchange.isSlotOpen() && !suggestionActionedOrVeryOutOfDate(p)) {
            return false;
        }

        return suggestionManager.isSuggestionNeeded() || suggestionManager.suggestionOutOfDate();
    }

    private boolean suggestionActionedOrVeryOutOfDate(Suggestion p) {
        if (p == null || p.isWaitSuggestion()) {
            return true;
        }
        if (p.actionedTick != -1 && p.actionedTick < client.getTickCount()) {
            return true;
        }
        return suggestionManager.suggestionVeryOutOfDate();
    }

    private boolean isUncollectedOutOfSync() {
        if (client.getTickCount() <= uncollectedManager.getLastUncollectedAddedTick() + 2) {
            return false;
        }
        if(!grandExchange.isHomeScreenOpen() || grandExchange.isCollectButtonVisible()) {
            return false;
        }
        if(uncollectedManager.HasUncollected(osrsLoginManager.getAccountHash())) {
            return true;
        }
        if(suggestionPanel.isCollectItemsSuggested()) {
            return true;
        }
        return false;
    }

    /** Works out the next suggestion with the local engine and hands it to the usual result handling. */
    public void fetchLocalSuggestion() {
        suggestionManager.setSuggestionNeeded(false);
        if (!osrsLoginManager.isValidLoginState()) {
            suggestionManager.setSuggestionRefreshPending(false);
            return;
        }
        if (suggestionManager.isSuggestionRequestInProgress()) {
            return;
        }
        AccountStatus accountStatus = accountStatusManager.getAccountStatus();
        if (accountStatus == null) {
            suggestionManager.setSuggestionRefreshPending(false);
            return;
        }
        Suggestion oldSuggestion = suggestionManager.getSuggestion();
        suggestionManager.setSuggestionRequestInProgress(true);
        suggestionManager.setSuggestionRefreshPending(false);
        // the suggestion graph is not built here: the Live graphs window loads its own data from the Wiki
        suggestionManager.setGraphDataReadingInProgress(false);
        suggestionPanel.refresh();
        log.debug("tick {} computing local suggestion", client.getTickCount());
        Suggestion newSuggestion;
        try {
            newSuggestion = engineAdapter.computeSuggestion(accountStatus, osrsLoginManager.getAccountHash(), Instant.now().getEpochSecond());
        } catch (RuntimeException e) {
            log.warn("local suggestion engine failed", e);
            suggestionManager.setSuggestion(null);
            suggestionManager.setSuggestionError(new HttpResponseException(0, "Could not work out a suggestion", e));
            suggestionManager.setSuggestionRequestInProgress(false);
            suggestionPanel.refresh();
            return;
        }
        handleSuggestionReceived(oldSuggestion, newSuggestion, accountStatus);
        if (newSuggestion.isLoadingPrices()) {
            // the engine waits for the Wiki prices: look again on the next tick instead of after the usual 10 seconds
            suggestionManager.setSuggestionNeeded(true);
        }
    }

    private synchronized void handleSuggestionReceived(Suggestion oldSuggestion, Suggestion newSuggestion, AccountStatus accountStatus) {
        if (!suggestionManager.isSuggestionRequestInProgress()) {
            log.info("discarding suggestion as no request in progress {}", newSuggestion);
            return;
        }
        suggestionManager.setSuggestion(newSuggestion);
        suggestionLogger.logSuggestion(osrsLoginManager.getAccountHash(), newSuggestion,
                engineAdapter.getLastComputation(), Instant.now().getEpochSecond());
        suggestionManager.setSuggestionError(null);
        suggestionManager.setSuggestionRequestInProgress(false);
        log.debug("Received suggestion: {}", newSuggestion.toString());
        accountStatusManager.resetSkipSuggestion();
        offerManager.setOfferJustPlaced(false);
        suggestionPanel.refresh();
        showNotifications(oldSuggestion, newSuggestion, accountStatus);
        if (client.getVarcIntValue(VarClientInt.INPUT_TYPE) == 14) {
            clientThread.invokeLater(gePreviousSearch::showSuggestedItemInSearch);
        }
    }

    void showNotifications(Suggestion oldSuggestion, Suggestion newSuggestion, AccountStatus accountStatus) {
        if (shouldNotify(newSuggestion, oldSuggestion)) {
            String msg = newSuggestion.toMessage();
            if (config.enableTrayNotifications()) {
                notifier.notify(msg);
            }
            if (!sidePanel.isShowing() && config.enableChatNotifications()) {
                showChatNotifications(newSuggestion, accountStatus);
            }
        }
    }

    static boolean shouldNotify(Suggestion newSuggestion, Suggestion oldSuggestion) {
        if (newSuggestion.isWaitSuggestion()) {
            return false;
        }
        if (oldSuggestion != null && newSuggestion.equals(oldSuggestion)) {
            return false;
        }
        return true;
    }

    private void showChatNotifications(Suggestion newSuggestion, AccountStatus accountStatus) {
        if (accountStatus.isCollectNeeded(newSuggestion, grandExchange.isSetupOfferOpen())) {
            clientThread.invokeLater(() -> showChatNotification("Flip Assistant: Collect items"));
        }
        clientThread.invokeLater(() -> showChatNotification(newSuggestion.toMessage()));
    }

    private void showChatNotification(String message) {
        String chatMessage = new ChatMessageBuilder()
                .append(config.chatTextColor(), message)
                .build();
        client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", chatMessage, "");
    }
}
