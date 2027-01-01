package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.controller.*;
import com.flipassistant.engine.Horizon;
import com.flipassistant.local.LocalTradeTracker;
import com.flipassistant.model.*;
import com.flipassistant.ui.flipsdialog.FlipsDialogController;
import com.flipassistant.ui.livegraphs.LiveGraphsWindow;
import com.flipassistant.util.ProfitCalculator;
import joptsimple.internal.Strings;
import lombok.Builder;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import static com.flipassistant.ui.UIUtilities.*;
import static com.flipassistant.util.Constants.MIN_GP_NEEDED_TO_FLIP;


@Singleton
@Slf4j
public class SuggestionPanel extends JPanel {
    private static final int DEFAULT_PANEL_HEIGHT = 172;

    // dependencies
    private final FlipAssistantConfig config;
    private final SuggestionManager suggestionManager;
    private final SuggestionPreferencesManager suggestionPreferencesManager;
    private final AccountStatusManager accountStatusManager;
    public final PauseButton pauseButton;
    private final JButton blockButton = new JButton();
    private final OsrsLoginManager osrsLoginManager;
    private final Client client;
    private final PausedManager pausedManager;
    private final GrandExchangeUncollectedManager uncollectedManager;
    private final ClientThread clientThread;
    private final HighlightController highlightController;
    private final ItemManager itemManager;
    private final GrandExchange grandExchange;
    private final FlipsDialogController flipsDialogController;
    private final ProfitCalculator profitCalculator;
    private final LiveGraphsWindow liveGraphsWindow;
    private final LocalTradeTracker localTradeTracker;
    private final TransactionManager transactionManager;


    private final JLabel suggestionText = new JLabel();
    private final JLabel suggestionIcon = new JLabel(new ImageIcon(ImageUtil.loadImageResource(getClass(),"/small_open_arrow.png")));
    private final JPanel suggestionTextContainer = new JPanel();
    private final JLabel additionalInfoText = new JLabel();
    public final Spinner spinner = new Spinner();
    private JLabel skipButton;
    private JLabel keepButton;
    private final JPanel buttonContainer = new JPanel();
    private final JPanel suggestedActionPanel;
    private final PreferencesPanel preferencesPanel;
    private final JLayeredPane layeredPane = new JLayeredPane();
    private volatile boolean isPreferencesPanelVisible = false;
    private final JLabel gearButton;
    private final SuggestionController suggestionController;
    private static final String COLLECT_ITEMS = "Collect items";
    private volatile boolean collectItemsSuggested;
    private final AtomicLong refreshGeneration = new AtomicLong();
    private final SuggestionChips chips = new SuggestionChips();
    private volatile Consumer<Suggestion> suggestionListener;
    private static final String HIGHLIGHTED_COLOR = "yellow";

    private String serverMessage = "";

    private enum DisplayMode {
        MESSAGE, LOADING, SUGGESTION, EMPTY
    }

    @Value
    @Builder
    private static class DisplaySnapshot {
        DisplayMode mode;
        String text;
        String serverMessage;
        String additionalInfo;
        String tooltip;
        AsyncBufferedImage image;
        boolean showButtons;
        Suggestion suggestion;
        Horizon horizon;
        Double confidence;
    }

    /**
     * Called on the Swing thread each time a suggestion is shown on the card (also a wait suggestion), so the
     * graph and the Next up list beside the card can follow it.
     */
    public void setSuggestionListener(Consumer<Suggestion> listener) {
        this.suggestionListener = listener;
    }

    public void setServerMessage(String serverMessage) {
        this.serverMessage = serverMessage == null ? "" : serverMessage;
    }


    @Inject
    public SuggestionPanel(FlipAssistantConfig config,
                           SuggestionManager suggestionManager,
                           SuggestionPreferencesManager suggestionPreferencesManager,
                           AccountStatusManager accountStatusManager,
                           PauseButton pauseButton,
                           PreferencesPanel preferencesPanel,
                           OsrsLoginManager osrsLoginManager,
                           Client client, PausedManager pausedManager,
                           GrandExchangeUncollectedManager uncollectedManager,
                           ClientThread clientThread,
                           HighlightController highlightController,
                           ItemManager itemManager,
                           GrandExchange grandExchange, FlipsDialogController flipsDialogController, ProfitCalculator profitCalculator,
                           SuggestionController suggestionController,
                           LiveGraphsWindow liveGraphsWindow,
                           LocalTradeTracker localTradeTracker,
                           TransactionManager transactionManager) {
        this.localTradeTracker = localTradeTracker;
        this.transactionManager = transactionManager;
        this.liveGraphsWindow = liveGraphsWindow;
        this.suggestionController = suggestionController;
        this.preferencesPanel = preferencesPanel;
        this.config = config;
        this.suggestionManager = suggestionManager;
        this.suggestionPreferencesManager = suggestionPreferencesManager;
        this.accountStatusManager = accountStatusManager;
        this.pauseButton = pauseButton;
        this.osrsLoginManager = osrsLoginManager;
        this.client = client;
        this.pausedManager = pausedManager;
        this.uncollectedManager = uncollectedManager;
        this.clientThread = clientThread;
        this.highlightController = highlightController;
        this.itemManager = itemManager;
        this.grandExchange = grandExchange;
        this.flipsDialogController = flipsDialogController;
        this.profitCalculator = profitCalculator;

        layeredPane.setLayout(null);
        suggestedActionPanel =darkPanel(new BorderLayout(), ColorScheme.DARKER_GRAY_COLOR);
        suggestedActionPanel.setBorder(BorderFactory.createEmptyBorder(10, 5, 10, 5));
        suggestedActionPanel.setBounds(0, 0, MainPanel.CONTENT_WIDTH, DEFAULT_PANEL_HEIGHT);

        JPanel suggestionContainer = darkPanel(new BorderLayout(), ColorScheme.DARKER_GRAY_COLOR);
        suggestionContainer.setPreferredSize(new Dimension(MainPanel.CONTENT_WIDTH - 10, 107));
        suggestedActionPanel.add(suggestionContainer, BorderLayout.CENTER);

        // Center panel for main suggestion content (icon and text)
        JPanel suggestionMainPanel = darkPanel(new CardLayout(), ColorScheme.DARKER_GRAY_COLOR);
        suggestionContainer.add(suggestionMainPanel, BorderLayout.CENTER);

        suggestionTextContainer.setLayout(new BoxLayout(suggestionTextContainer, BoxLayout.X_AXIS));
        suggestionTextContainer.add(Box.createHorizontalGlue());
        suggestionTextContainer.add(suggestionIcon);
        suggestionTextContainer.add(suggestionText);
        suggestionTextContainer.add(Box.createHorizontalGlue());
        suggestionTextContainer.setOpaque(true);
        suggestionTextContainer.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        suggestionIcon.setVisible(false);
        suggestionIcon.setOpaque(true);
        suggestionIcon.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        suggestionIcon.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));

        suggestionText.setHorizontalAlignment(SwingConstants.CENTER);
        suggestionText.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 3));
        suggestionMainPanel.add(suggestionTextContainer);

        suggestionMainPanel.add(spinner);

        // Add expected profit text to SOUTH of suggestionContainer
        additionalInfoText.setHorizontalAlignment(SwingConstants.CENTER);
        additionalInfoText.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
        additionalInfoText.setText("");
        additionalInfoText.setBorder(BorderFactory.createEmptyBorder(0, 6, 4, 6)); // top, left, bottom, right
        JPanel infoAndChips = darkPanel(new BorderLayout(), ColorScheme.DARKER_GRAY_COLOR);
        infoAndChips.add(additionalInfoText, BorderLayout.CENTER);
        infoAndChips.add(chips, BorderLayout.SOUTH);
        suggestionContainer.add(infoAndChips, BorderLayout.SOUTH);

        setupButtonContainer();
        suggestedActionPanel.add(buttonContainer, BorderLayout.SOUTH);

        layeredPane.add(suggestedActionPanel, JLayeredPane.DEFAULT_LAYER);
        this.preferencesPanel.setVisible(false);

        // Create and add the gear button
        gearButton = UIUtilities.gearButton("Settings", this::handleGearClick);
        gearButton.setEnabled(true);
        gearButton.setFocusable(true);
        gearButton.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        gearButton.setOpaque(true);

        setLayout(new BorderLayout());
        setBackground(ColorScheme.DARKER_GRAY_COLOR);
        // Settings sit above the card (BorderLayout NORTH) and the card pane (card + gear) keeps its own fixed height
        // below them, so opening settings pushes the card down instead of covering it.
        layeredPane.setPreferredSize(new Dimension(MainPanel.CONTENT_WIDTH, DEFAULT_PANEL_HEIGHT));
        JPanel column = new JPanel(new BorderLayout());
        column.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        column.add(this.preferencesPanel, BorderLayout.NORTH);
        column.add(layeredPane, BorderLayout.CENTER);
        // The gear overlays the whole column at a fixed spot, so it stays top-left whether settings are open or closed.
        JLayeredPane columnWithGear = new JLayeredPane() {
            @Override
            public Dimension getPreferredSize() {
                return column.getPreferredSize();
            }

            @Override
            public void doLayout() {
                column.setBounds(0, 0, getWidth(), getHeight());
                gearButton.setBounds(5, 5, 20, 20);
            }
        };
        columnWithGear.add(column, JLayeredPane.DEFAULT_LAYER);
        columnWithGear.add(gearButton, JLayeredPane.MODAL_LAYER);
        add(columnWithGear, BorderLayout.NORTH);
    }

    private void handleGearClick() {
        isPreferencesPanelVisible = !isPreferencesPanelVisible;
        preferencesPanel.setVisible(isPreferencesPanelVisible);

        refresh();
        revalidate();
        repaint();
    }

    private void setupButtonContainer() {
        buttonContainer.setLayout(new BorderLayout());
        buttonContainer.setBackground(ColorScheme.DARKER_GRAY_COLOR);

        JPanel centerPanel = darkPanel(new GridLayout(1, 5, 15, 0), ColorScheme.DARKER_GRAY_COLOR);

        // one graph button: the Live graphs window (the portfolio button was dropped; the Profit log tab has the stats)
        BufferedImage graphIcon = ImageUtil.loadImageResource(getClass(), "/graph.png");
        centerPanel.add(buildButton(graphIcon, "Live graphs", liveGraphsWindow::open));

        centerPanel.add(pauseButton);

        BufferedImage keepIcon = ImageUtil.loadImageResource(getClass(), "/keep.png");
        keepButton = buildButton(keepIcon, null, this::confirmAndKeep);
        centerPanel.add(keepButton);

        BufferedImage blockImg = ImageUtil.loadImageResource(getClass(), "/block.png");
        ImageIcon blockIcon = new ImageIcon(blockImg);
        ImageIcon blockIconHover = new ImageIcon(ImageUtil.luminanceScale(blockImg, BUTTON_HOVER_LUMINANCE));
        blockButton.setIcon(blockIcon);
        blockButton.setToolTipText("Block this item");
        blockButton.setFocusPainted(false);
        blockButton.setBorderPainted(false);
        blockButton.setContentAreaFilled(false);
        blockButton.addActionListener(e -> confirmAndBlock());
        addHoverIcons(blockButton, () -> blockIcon, () -> blockIconHover);
        centerPanel.add(blockButton);

        BufferedImage skipIcon = ImageUtil.loadImageResource(getClass(), "/skip.png");
        skipButton = buildButton(skipIcon, "Skip suggestion", () -> {
            // the same path as the keybind: excludes the item in the engine, logs the skip once, refreshes the card
            clientThread.invoke(suggestionController::skipSuggestion);
        });
        centerPanel.add(skipButton);

        buttonContainer.add(centerPanel, BorderLayout.CENTER);
    }

    private void confirmAndKeep() {
        Suggestion s = suggestionManager.getSuggestion();
        if (s == null || s.getType() != SuggestionType.SELL) {
            return;
        }
        long accountHash = osrsLoginManager.getAccountHash();
        int choice = JOptionPane.showConfirmDialog(
                keepButton,
                "Not a flip? Flip Assistant will forget the " + s.getName() + " you bought and have not sold yet.\n"
                        + "It stops asking you to sell it and leaves it out of the profit log.\n\n"
                        + "Units you already put up for sale are not affected. This does not lock or block the item:\n"
                        + "buying more of it can still be suggested.\n"
                        + "You can't undo this.",
                "Keep item",
                JOptionPane.YES_NO_OPTION
        );
        if (choice == JOptionPane.YES_OPTION) {
            // on the client thread, where fills are booked, so a sale cannot land halfway
            clientThread.invoke(() -> keep(accountHash, s.getItemId()));
        }
    }

    private void keep(long accountHash, int itemId) {
        if (client.getAccountHash() != accountHash) {
            return; // logged out or switched account while the question was open
        }
        int forSale = 0; // already up for sale: still a flip
        for (GrandExchangeOffer o : client.getGrandExchangeOffers()) {
            if (o != null && o.getState() == GrandExchangeOfferState.SELLING && o.getItemId() == itemId) {
                forSale += o.getTotalQuantity() - o.getQuantitySold();
            }
        }
        localTradeTracker.keepItem(accountHash, itemId, forSale);
        transactionManager.keepItem(accountHash, itemId, forSale);
        suggestionManager.setSuggestion(null); // the old card must not stay up while an offer screen is open
        suggestionManager.setSuggestionNeeded(true);
    }

    private void confirmAndBlock() {
        Suggestion s = suggestionManager.getSuggestion();
        if (s == null) {
            log.debug("No current suggestion to block.");
            return;
        }

        String itemName = s.getName() != null ? s.getName() : "this item";
        int choice = JOptionPane.showConfirmDialog(
                blockButton,
                "Do you want to block " + itemName + "?",
                "Confirm Block",
                JOptionPane.YES_NO_OPTION
        );

        if (choice == JOptionPane.YES_OPTION) {
            suggestionPreferencesManager.blockItem(s.getItemId());
            log.debug("Blocked item with ID {} ({})", s.getItemId(), itemName);
            suggestionManager.setSuggestionNeeded(true);
        } else {
            log.debug("User canceled blocking for {}", itemName);
        }
    }


    private void setItemIcon(AsyncBufferedImage image) {
        if (image != null) {
            image.addTo(suggestionIcon);
            suggestionIcon.setVisible(true);
        }
    }

    private void setAdditionalInfoText(String text, String tooltip) {
        additionalInfoText.setText("<html><center>" + text + "</center></html>");
        additionalInfoText.setToolTipText(tooltip);
        suggestionText.setToolTipText(tooltip);
    }

    private static String quantityNameAndPrice(Suggestion suggestion, NumberFormat formatter) {
        return " <FONT COLOR=" + HIGHLIGHTED_COLOR + ">" + formatter.format(suggestion.getQuantity()) + "</FONT><br>" +
                "<FONT COLOR=white>" + suggestion.getName() + "</FONT><br>" +
                "for <FONT COLOR=" + HIGHLIGHTED_COLOR + ">" + formatter.format(suggestion.getPrice()) + "</FONT> gp<br>";
    }

    private DisplaySnapshot buildSuggestionSnapshot(Suggestion suggestion, AccountStatus accountStatus) {
        NumberFormat formatter = NumberFormat.getNumberInstance();
        String suggestionString = "<html><center>";
        AsyncBufferedImage image = null;
        SuggestionType suggestionType = suggestion.getType();
        if (suggestionType == null) {
            suggestionString += "Error processing suggestion<br>";
        } else {
        switch (suggestionType) {
            case WAIT:
                suggestionString += "Wait <br>";
                break;
            case ABORT:
                suggestionString += "Abort offer for<br><FONT COLOR=white>" + suggestion.getName() + "<br></FONT>";
                image = itemManager.getImage(suggestion.getItemId());
                break;
            case BUY:
                suggestionString += (suggestion.isHold() ? "Buy and hold" : "Buy") + quantityNameAndPrice(suggestion, formatter);
                image = itemManager.getImage(suggestion.getItemId());
                break;
            case SELL:
            case MODIFY_BUY:
            case MODIFY_SELL:
                String action = suggestion.isBuySuggestion() ? "buy" : "sell";
                if (suggestion.isModifySuggestion()) {
                    suggestionString += "Modify " + action +
                            "<br>" +
                            "<FONT COLOR=white>" + suggestion.getName() + "</FONT><br>" +
                            "to <FONT COLOR=" + HIGHLIGHTED_COLOR + ">" + formatter.format(suggestion.getPrice()) + "</FONT> gp<br>";
                } else {
                    suggestionString += (accountStatus.shouldSellFromBank(suggestion) ? "Sell from bank" : suggestion.isSellSuggestion() ? "Sell" : "Buy") + quantityNameAndPrice(suggestion, formatter);
                }
                image = itemManager.getImage(suggestion.getItemId());
                break;
            default:
                suggestionString += "Error processing suggestion<br>";
        }
        }
        String additionalInfoMessage = Strings.isNullOrEmpty(suggestion.getMessage()) ? "" : "<br>" + suggestion.getMessage();

        suggestionString += "</center></html>";
        String additionalInfo = additionalInfoMessage;
        String tooltip = null;
        if (suggestion.isBuySuggestion()) {
            additionalInfo = formatExpectedProfitAndDuration(suggestion.getExpectedProfit(), suggestion.getExpectedDuration()) + additionalInfoMessage;
            tooltip = formatSuggestionTooltip(suggestion, suggestion.getFullProfit());
        } else if (suggestion.isSellSuggestion() || suggestion.getExpectedProfit() != null) {
            // SELL, MODIFY sell, ABORT and COLLECT: the engine's projected profit (a loss shows red), none when unknown
            Double profit = suggestion.getExpectedProfit();
            String text = profit == null ? "" : formatSellProfitLossAndDuration(profit, suggestion.getExpectedDuration());
            additionalInfo = text + additionalInfoMessage;
            tooltip = formatSuggestionTooltip(suggestion, profit);
        }
        return DisplaySnapshot.builder()
                .mode(DisplayMode.SUGGESTION)
                .text(suggestionString)
                .serverMessage(suggestion.getMessage())
                .additionalInfo(additionalInfo)
                .tooltip(tooltip)
                .image(image)
                .showButtons(!suggestion.isWaitSuggestion())
                .suggestion(suggestion)
                .horizon(suggestion.isWaitSuggestion() ? null : suggestion.getHorizon())
                .confidence(suggestion.isWaitSuggestion() ? null : suggestion.getConfidence())
                .build();
    }

    public void setMessage(String message) {
        additionalInfoText.setVisible(false);
        clearSuggestionTooltips();
        collectItemsSuggested = message != null && message.startsWith(COLLECT_ITEMS);
        setButtonsVisible(false);
        chips.setVisible(false);

        String displayMessage = message;
        suggestionText.setCursor(new Cursor(Cursor.DEFAULT_CURSOR));
        suggestionText.setText("<html><center>" + displayMessage + "<br>" + serverMessage + "</center></html>");
        suggestionText.setMaximumSize(new Dimension(suggestionText.getPreferredSize().width, Integer.MAX_VALUE));
        suggestionTextContainer.revalidate();
        suggestionTextContainer.repaint();
    }

    public boolean isCollectItemsSuggested() {
        return collectItemsSuggested;
    }

    public void showLoading() {
        collectItemsSuggested = false;
        suggestionTextContainer.setVisible(false);
        setServerMessage("");
        spinner.show();
        setButtonsVisible(false);
        chips.setVisible(false);
        suggestionIcon.setVisible(false);
        additionalInfoText.setText("");
        clearSuggestionTooltips();
        additionalInfoText.setVisible(false);
        suggestionText.setText("");
    }

    public void hideLoading() {
        spinner.hide();
        suggestionTextContainer.setVisible(true);
        additionalInfoText.setVisible(true);
    }

    private void setButtonsVisible(boolean visible) {
        skipButton.setVisible(visible);
        keepButton.setVisible(visible);
        blockButton.setVisible(visible);
        suggestionIcon.setVisible(visible);
    }

    /** "Collect items", then one line per slot with something to collect (read on the client thread). */
    private String collectText() {
        Map<Integer, Map<Integer, Long>> bySlot = CollectSummary.finishedSlots(
                uncollectedManager.snapshotBySlot(osrsLoginManager.getAccountHash()),
                accountStatusManager.getAccountStatus().getOffers());
        StringBuilder text = new StringBuilder(COLLECT_ITEMS);
        for (String line : CollectSummary.lines(bySlot, id -> itemManager.getItemComposition(id).getName())) {
            text.append("<br>").append(line.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
        }
        return text.toString();
    }

    private DisplaySnapshot messageSnapshot(String message, String serverMessage) {
        return DisplaySnapshot.builder()
                .mode(DisplayMode.MESSAGE)
                .text(message)
                .serverMessage(serverMessage)
                .build();
    }

    private DisplaySnapshot buildDisplaySnapshot() {
        if (pausedManager.isPaused()) {
            return messageSnapshot("Suggestions are paused", "");
        }
        String errorMessage = osrsLoginManager.getInvalidStateDisplayMessage();
        if (errorMessage != null) {
            return messageSnapshot(errorMessage, "");
        }
        if (suggestionManager.isSuggestionRequestInProgress() || suggestionManager.isSuggestionRefreshPending()) {
            return DisplaySnapshot.builder().mode(DisplayMode.LOADING).build();
        }
        HttpResponseException suggestionError = suggestionManager.getSuggestionError();
        if (suggestionError != null) {
            highlightController.redraw();
            return messageSnapshot("Error: " + suggestionError.getMessage(), "");
        }
        Suggestion suggestion = suggestionManager.getSuggestion();
        if (suggestion == null) {
            return DisplaySnapshot.builder().mode(DisplayMode.EMPTY).build();
        }
        AccountStatus accountStatus = accountStatusManager.getAccountStatus();
        if(accountStatus == null) {
            return DisplaySnapshot.builder().mode(DisplayMode.EMPTY).build();
        }
        String message = suggestion.getMessage();
        boolean collectNeeded = accountStatus.isCollectNeeded(suggestion, grandExchange.isSetupOfferOpen());
        if(collectNeeded && !uncollectedManager.HasUncollected(osrsLoginManager.getAccountHash())) {
            log.warn("tick {} collect is suggested but there is nothing to collect! suggestion: {} {} {}", client.getTickCount(), suggestion.getType(), suggestion.getQuantity(), suggestion.getItemId());
        }
        DisplaySnapshot snapshot;
        if (collectNeeded) {
            Double collectProfit = suggestion.getExpectedProfit();
            String profitLine = collectProfit == null ? "" : "<br>" + formatSellProfitLossAndDuration(collectProfit, null);
            snapshot = messageSnapshot(collectText(), profitLine.isEmpty() ? message : (message == null ? "" : message) + profitLine);
        } else if (suggestion.isWaitSuggestion() && !grandExchange.isOpen() && accountStatus.emptySlotExists()) {
            snapshot = messageSnapshot("Open the Grand Exchange<br>to get a flip suggestion", message);
        } else if (suggestion.isWaitSuggestion() && accountStatus.moreGpNeeded()) {
            snapshot = messageSnapshot("Add at least <FONT COLOR=" + HIGHLIGHTED_COLOR + ">"
                    + NumberFormat.getNumberInstance().format(MIN_GP_NEEDED_TO_FLIP)
                    + "</FONT> gp<br>to your inventory<br>to get a flip suggestion", message);
        } else {
            snapshot = buildSuggestionSnapshot(suggestion, accountStatus);
        }
        highlightController.redraw();
        return snapshot;
    }

    public void refresh() {
        long generation = refreshGeneration.incrementAndGet();
        clientThread.invokeLater(() -> {
            if (generation != refreshGeneration.get()) {
                return;
            }
            log.debug("refreshing suggestion panel {}", client.getGameState());
            DisplaySnapshot snapshot = buildDisplaySnapshot();
            SwingUtilities.invokeLater(() -> {
                if (generation == refreshGeneration.get()) {
                    applyDisplaySnapshot(snapshot);
                }
            });
        });
    }

    private void applyDisplaySnapshot(DisplaySnapshot snapshot) {
        if (isPreferencesPanelVisible) {
            preferencesPanel.refresh();
        }
        if (snapshot.getMode() == DisplayMode.LOADING) {
            showLoading();
            return;
        }
        hideLoading();
        setServerMessage(snapshot.getServerMessage());
        if (snapshot.getMode() == DisplayMode.MESSAGE) {
            setMessage(snapshot.getText());
            return;
        }
        if (snapshot.getMode() == DisplayMode.EMPTY) {
            collectItemsSuggested = false;
            chips.setVisible(false);
            return;
        }
        collectItemsSuggested = false;
        suggestionTextContainer.setVisible(false);
        clearSuggestionTooltips();
        setButtonsVisible(snapshot.isShowButtons());
        // greyed out instead of hidden, so the other buttons do not move between buys and sells
        boolean canKeep = snapshot.getSuggestion().getType() == SuggestionType.SELL;
        keepButton.setEnabled(canKeep);
        keepButton.setToolTipText(canKeep ? "Keep item: not a flip, stop asking me to sell it"
                : "Keep item: only works when the card tells you to sell");
        suggestionIcon.setVisible(false);
        setItemIcon(snapshot.getImage());
        suggestionText.setText(snapshot.getText());
        suggestionText.setMaximumSize(new Dimension(suggestionText.getPreferredSize().width, Integer.MAX_VALUE));
        setAdditionalInfoText(snapshot.getAdditionalInfo(), snapshot.getTooltip());
        suggestionTextContainer.setVisible(true);
        suggestionTextContainer.revalidate();
        suggestionTextContainer.repaint();
        chips.update(snapshot.getHorizon(), snapshot.getConfidence());
        Consumer<Suggestion> listener = suggestionListener;
        if (listener != null) {
            listener.accept(snapshot.getSuggestion());
        }
        liveGraphsWindow.onSuggestion(snapshot.getSuggestion());
    }

    private String formatSellProfitLossAndDuration(Double expectedProfit, Double expectedDuration) {
        String formattedProfit = formatProfit(expectedProfit);
        Color color = config.profitAmountColor();
        if(expectedProfit < 0) {
            color = config.lossAmountColor();
        }
        String text = boldColor(formattedProfit, color) + " profit";
        if (expectedDuration != null) {
            String formattedDuration = formatSuggestionDuration(expectedDuration);
            text += " in <b>" + formattedDuration + "</b>";
        }
        return text;
    }

    private String formatExpectedProfitAndDuration(Double expectedProfit, Double expectedDuration) {
        if (expectedProfit == null || expectedDuration == null) {
            return "";
        }
        String formattedProfit = formatProfit(expectedProfit);
        String formattedDuration = formatSuggestionDuration(expectedDuration);
        return "Likely " + boldColor(formattedProfit, config.profitAmountColor()) + " profit in <b>" + formattedDuration + "</b>";
    }

    private String formatSuggestionTooltip(Suggestion suggestion, Double suggestionProfit) {
        String roiLine = formatRoiTooltipLine(suggestion, suggestionProfit);
        String costLine = formatCostTooltipLine(suggestion);
        if (roiLine == null && costLine == null) {
            return null;
        }
        StringBuilder tooltip = new StringBuilder("<html>");
        appendTooltipLine(tooltip, roiLine);
        appendTooltipLine(tooltip, costLine);
        return tooltip.append("</html>").toString();
    }

    private void appendTooltipLine(StringBuilder tooltip, String line) {
        if (line == null) {
            return;
        }
        if (tooltip.length() > "<html>".length()) {
            tooltip.append("<br>");
        }
        tooltip.append(line);
    }

    private String formatCostTooltipLine(Suggestion suggestion) {
        Long cost = profitCalculator.calculateSuggestionCostBasis(suggestion);
        if (cost == null) {
            return null;
        }
        return "Cost: <font color='#FFFFFF'>" + UIUtilities.quantityToRSDecimalStack(cost, false) + " gp</font>";
    }

    private String formatRoiTooltipLine(Suggestion suggestion, Double suggestionProfit) {
        if (suggestionProfit == null) {
            return null;
        }
        Double roi = profitCalculator.calculateSuggestionRoi(suggestion, suggestionProfit);
        if (roi == null) {
            return null;
        }
        Color roiColor = UIUtilities.getProfitColor(roi, config);
        return (suggestion.isBuySuggestion() ? "ROI if all of it sells" : "ROI") + ": <font color='" + colorHex(roiColor) + "'>" + formatRoi(roi) + "</font>";
    }

    private void clearSuggestionTooltips() {
        additionalInfoText.setToolTipText(null);
        suggestionText.setToolTipText(null);
    }

    private String boldColor(String text, Color color) {
        return "<b><font color='" + colorHex(color) + "'>" + text + "</font></b>";
    }

    private String formatRoi(double roi) {
        return String.format(Locale.ENGLISH, "%.2f%%", roi * 100.0d);
    }

    private String formatProfit(double profit) {
        if (Math.abs(profit) >= 1_000_000) {
            return String.format("%.1fM", profit / 1_000_000).replace(".0", "");
        } else if (Math.abs(profit) >= 1_000) {
            return String.format("%.1fK", profit / 1_000).replace(".0", "");
        } else {
            return String.format("%.0f", profit);
        }
    }
}
