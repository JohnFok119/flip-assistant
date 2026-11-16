package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.controller.*;
import com.flipassistant.log.HorizonSplit;
import com.flipassistant.log.SuggestionLogger;
import com.flipassistant.model.*;
import com.flipassistant.ui.components.AccountDropdown;
import com.flipassistant.ui.components.IntervalDropdown;
import com.flipassistant.ui.flipsdialog.FlipsDialogController;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.ImageUtil;


import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

import static com.flipassistant.util.FormatUtil.formatDurationSince;
import static com.flipassistant.ui.UIUtilities.BUTTON_HOVER_LUMINANCE;

@Slf4j
@Singleton
public class StatsPanelV2 extends JPanel {
    private static final int SUB_INFO_ROW_VERTICAL_PADDING = 3;
    private static final int SUB_INFO_ROW_HEIGHT = 18;

    public final BufferedImage ARROW_ICON = ImageUtil.loadImageResource(getClass(),"/small_open_arrow.png");
    public final Icon OPEN_ICON = new ImageIcon(ARROW_ICON);
    public final Icon CLOSE_ICON = new ImageIcon(ImageUtil.rotateImage(ARROW_ICON, Math.toRadians(90)));
    public final BufferedImage FLIPS_DIALOG_ICON = ImageUtil.recolorImage(ImageUtil.resizeImage(ImageUtil.loadImageResource(getClass(),"/popout-flips.png"), 20, 20),ColorScheme.LIGHT_GRAY_COLOR);
    public final Icon FLIPS_DIALOG = new ImageIcon(FLIPS_DIALOG_ICON);
    public final Icon HIGHLIGHTED_FLIPS_DIALOG = new ImageIcon(ImageUtil.luminanceScale(FLIPS_DIALOG_ICON, BUTTON_HOVER_LUMINANCE));

    private static final int SESSION_TIME_ROW = 2;
    private static final int HOURLY_PROFIT_ROW = 3;

    // dependencies
    private final LocalAccounts localAccounts;
    private final OsrsLoginManager osrsLoginManager;
    private final FlipAssistantConfig config;
    private final FlipManager flipManager;
    private final SessionManager sessionManager;
    private final ClientThread clientThread;
    private final FlipsDialogController flipsDialogController;
    private final SuggestionLogger suggestionLogger;
    private final Client client;
    private final TransactionManager transactionManager;
    private final ScheduledExecutorService executorService;

    // state
    private IntervalDropdown intervalDropdown;
    private final AccountDropdown accountDropdown;
    private final JButton sessionResetButton = new JButton("  Reset session ");
    private JPanel profitAndSubInfoPanel;
    private JPanel subInfoPanel;
    private final JPanel flipsPanel = new FlipsColumn();
    private final JLabel totalProfitVal = new JLabel("0 gp");
    private final JLabel roiVal = new JLabel("-0.00%");
    private final JLabel flipsMadeVal = new JLabel("0");
    private final JLabel sessionTimeVal = new JLabel("00:00:00");
    private final JLabel hourlyProfitVal = new JLabel("0 gp/hr");
    private final Paginator paginator;
    private final JButton flipsDialogButton = new JButton();
    private final JButton exportLogButton = new JButton("Export log");
    private final ProfitSplitPanel profitSplitPanel;
    private final AtomicLong splitGeneration = new AtomicLong();
    private volatile LongConsumer sessionProfitListener;
    private volatile Consumer<SessionSummary> sessionSummaryListener;

    private volatile boolean lastValidState = false;

    // Modified constructor
    @Inject
    public StatsPanelV2(LocalAccounts localAccounts,
                        OsrsLoginManager osrsLoginManager,
                        FlipAssistantConfig config,
                        FlipManager FlipManager,
                        SessionManager sessionManager,
                        ClientThread clientThread,
                        FlipsDialogController flipsDialogController,
                        SuggestionLogger suggestionLogger,
                        Client client,
                        TransactionManager transactionManager,
                        ScheduledExecutorService executorService) {
        this.transactionManager = transactionManager;
        this.executorService = executorService;
        this.profitSplitPanel = new ProfitSplitPanel(config);
        this.suggestionLogger = suggestionLogger;
        this.client = client;
        this.localAccounts = localAccounts;
        this.osrsLoginManager = osrsLoginManager;
        this.sessionManager = sessionManager;
        this.config = config;
        this.flipManager = FlipManager;
        this.clientThread = clientThread;
        this.flipsDialogController = flipsDialogController;
        setLayout(new BorderLayout());

        setupTimeIntervalDropdown();
        setupProfitAndSubInfoPanel();
        setupSessionResetButton();
        setupFlipsDialogButton();
        setupExportLogButton();

        flipsPanel.setLayout(new BoxLayout(flipsPanel, BoxLayout.Y_AXIS));
        flipsPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        flipsPanel.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        JScrollPane scrollPane = new JScrollPane(flipsPanel);
        scrollPane.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        scrollPane.getVerticalScrollBar().setPreferredSize(new Dimension(2, 0));
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);

        // Create a main panel with vertical layout
        JPanel mainPanel = UIUtilities.verticalPanel(ColorScheme.DARKER_GRAY_COLOR);

        JPanel timeIntervalDropdownWrapper = new JPanel(new BorderLayout(0, 0));
        timeIntervalDropdownWrapper.setBorder(BorderFactory.createEmptyBorder()); // No border
        timeIntervalDropdownWrapper.add(intervalDropdown, BorderLayout.CENTER);
        timeIntervalDropdownWrapper.add(sessionResetButton, BorderLayout.EAST);
        timeIntervalDropdownWrapper.setMaximumSize(new Dimension(Integer.MAX_VALUE, timeIntervalDropdownWrapper.getPreferredSize().height));

        JPanel intervalRsAccountDropdownWrapper = new JPanel(new BorderLayout(0, 0));
        accountDropdown = new AccountDropdown(
                localAccounts::displayNameToAccountId,
                flipManager::setIntervalAccount,
                AccountDropdown.ALL_ACCOUNTS_DROPDOWN_OPTION
        );
        intervalRsAccountDropdownWrapper.setMaximumSize(new Dimension(Integer.MAX_VALUE, intervalRsAccountDropdownWrapper.getPreferredSize().height));
        intervalRsAccountDropdownWrapper.add(timeIntervalDropdownWrapper, BorderLayout.NORTH);
        intervalRsAccountDropdownWrapper.add(accountDropdown, BorderLayout.SOUTH);

        mainPanel.add(intervalRsAccountDropdownWrapper);
        mainPanel.add(profitAndSubInfoPanel);
        mainPanel.add(profitSplitPanel);
        mainPanel.add(recentFlipsHeading());
        mainPanel.add(scrollPane);

        add(mainPanel, BorderLayout.CENTER);

        paginator = new Paginator((i) -> refresh(true, lastValidState));

        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        bottomPanel.add(exportLogButton, BorderLayout.WEST);
        bottomPanel.add(paginator, BorderLayout.CENTER);
        bottomPanel.add(flipsDialogButton, BorderLayout.EAST);

        add(bottomPanel, BorderLayout.SOUTH);

        flipManager.setFlipsChangedCallback(() -> refresh(true, osrsLoginManager.isValidLoginState()));
    }

    private static JPanel recentFlipsHeading() {
        JLabel heading = new JLabel("RECENT FLIPS");
        heading.setFont(FontManager.getRunescapeSmallFont());
        heading.setForeground(PanelStyle.MUTED);
        heading.setBorder(BorderFactory.createEmptyBorder(6, 8, 2, 8));
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        wrapper.add(heading, BorderLayout.WEST);
        wrapper.setMaximumSize(new Dimension(Integer.MAX_VALUE, wrapper.getPreferredSize().height));
        return wrapper;
    }

    /** Told the session's profit (gp) every time the panel refreshes; used by the panel header. */
    public void setSessionProfitListener(LongConsumer listener) {
        this.sessionProfitListener = listener;
    }

    /** Told the session's summary (profit, flips made, flipping time) every time the panel refreshes. */
    public void setSessionSummaryListener(Consumer<SessionSummary> listener) {
        this.sessionSummaryListener = listener;
    }

    private void setupFlipsDialogButton() {
        flipsDialogButton.setIcon(FLIPS_DIALOG);
        flipsDialogButton.setOpaque(true);
        flipsDialogButton.setEnabled(true);
        flipsDialogButton.setFocusable(true);
        flipsDialogButton.setBorder(BorderFactory.createEmptyBorder(0,0,0,5));
        flipsDialogButton.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        flipsDialogButton.setToolTipText("Open flips dialog");

        flipsDialogButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                log.debug("opening flips dialog");
                flipsDialogController.showFlipsTab();
            }
        });
        UIUtilities.addHoverIcons(flipsDialogButton, () -> FLIPS_DIALOG, () -> HIGHLIGHTED_FLIPS_DIALOG);
    }

    private void setupExportLogButton() {
        exportLogButton.setToolTipText("Write the suggestion log and your transactions to one file");
        exportLogButton.setFocusPainted(false);
        exportLogButton.addActionListener(l -> clientThread.invoke(() -> {
            if (!osrsLoginManager.isValidLoginState()) {
                showChatMessage("Flip Assistant: log in to export your log");
                return;
            }
            String path = suggestionLogger.export(osrsLoginManager.getAccountHash(), Instant.now().getEpochSecond());
            showChatMessage(path == null
                    ? "Flip Assistant: could not write the export file"
                    : "Flip Assistant: log exported to " + path);
        }));
    }

    private void showChatMessage(String message) {
        client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", message, "");
    }

    private void setupSessionResetButton() {
        sessionResetButton.setBorder(BorderFactory.createEmptyBorder());
        sessionResetButton.addActionListener((l) -> {
            final int result = JOptionPane.showOptionDialog(SwingUtilities.getWindowAncestor(this), "<html>Are you sure you want to reset the session?</html>",
                    "Are you sure?", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE,
                    null, new String[]{"Yes", "No"}, "No");
            if (result == JOptionPane.YES_OPTION) {
                clientThread.invoke(() -> {
                    if (osrsLoginManager.isValidLoginState()) {
                        String displayName = osrsLoginManager.getPlayerDisplayName();
                        Integer accountId = localAccounts.getAccountId(osrsLoginManager.getAccountHash());
                        if(accountId != null) {
                            sessionManager.resetSession();
                            if (IntervalTimeUnit.SESSION.equals(intervalDropdown.getSelectedIntervalTimeUnit())) {
                                flipManager.setIntervalStartTime(sessionManager.getCachedSessionData().startTime);
                            }
                        }
                        refresh(true, osrsLoginManager.isValidLoginState());
                    }
                });
            }
        });
    }

    private void setupTimeIntervalDropdown() {
        intervalDropdown = new IntervalDropdown((intervalTimeUnit, intervalValue) -> {
            long startTime = IntervalDropdown.calculateStartTime(intervalTimeUnit, intervalValue, sessionManager.getCachedSessionData().startTime);
            flipManager.setIntervalStartTime((int) startTime);
        }, IntervalDropdown.ALL_TIME, true);
    }

    public void resetIntervalDropdownToSession() {
        intervalDropdown.resetToSession();
    }

    private JPanel buildSubInfoPanelItem(String key, JLabel value, Color valueColor) {
        return buildSubInfoPanelItem(key, value, valueColor, null);
    }

    private JPanel buildSubInfoPanelItem(String key, JLabel value, Color valueColor, Runnable onClick) {
        JPanel item = new JPanel(new BorderLayout());
        item.setBorder(new EmptyBorder(SUB_INFO_ROW_VERTICAL_PADDING, 2, SUB_INFO_ROW_VERTICAL_PADDING, 2));
        item.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        JLabel keyLabel = new JLabel(key);
        keyLabel.setFont(FontManager.getRunescapeSmallFont());
        item.add(keyLabel, BorderLayout.WEST);
        value.setFont(FontManager.getRunescapeSmallFont());
        value.setForeground(valueColor);
        item.add(value, BorderLayout.EAST);
        item.setMaximumSize(new Dimension(Integer.MAX_VALUE, SUB_INFO_ROW_HEIGHT));

        if (onClick != null) {
            item.setToolTipText("Open portfolio");
            keyLabel.setToolTipText("Open portfolio");
            value.setToolTipText("Open portfolio");

            MouseAdapter clickListener = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    onClick.run();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    item.setBackground(ColorScheme.DARKER_GRAY_COLOR.brighter());
                    item.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    item.setBackground(ColorScheme.DARKER_GRAY_COLOR);
                    item.setCursor(Cursor.getDefaultCursor());
                }
            };

            item.addMouseListener(clickListener);
            keyLabel.addMouseListener(clickListener);
            value.addMouseListener(clickListener);
        }

        return item;
    }

    private JPanel buildSubInfoPanel() {
        JPanel subInfoPanel = UIUtilities.verticalPanel(ColorScheme.DARKER_GRAY_COLOR);
        subInfoPanel.add(buildSubInfoPanelItem("Flips made:", flipsMadeVal, ColorScheme.LIGHT_GRAY_COLOR));
        subInfoPanel.add(buildSubInfoPanelItem("ROI:", roiVal, UIUtilities.TOMATO));
        subInfoPanel.add(buildSubInfoPanelItem("Session time:", sessionTimeVal, ColorScheme.GRAND_EXCHANGE_ALCH));
        subInfoPanel.add(buildSubInfoPanelItem("Hourly profit:", hourlyProfitVal, Color.WHITE));
        subInfoPanel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,0,1,0, ColorScheme.DARK_GRAY_COLOR),
                new EmptyBorder(2, 5, 5, 5)));
        return subInfoPanel;
    }

    private void setupProfitAndSubInfoPanel() {
        profitAndSubInfoPanel = UIUtilities.verticalPanel(ColorScheme.DARK_GRAY_COLOR);

        // Create the header panel that can be clicked to expand/collapse sub info
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        headerPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1,0,1,0, ColorScheme.DARK_GRAY_COLOR),
                new EmptyBorder(4, 0, 4, 0)));

        final JLabel profitTitle = new JLabel("Profit: ");
        profitTitle.setFont(FontManager.getRunescapeBoldFont());

        totalProfitVal.setForeground(ColorScheme.GRAND_EXCHANGE_PRICE);
        totalProfitVal.setFont(FontManager.getRunescapeBoldFont().deriveFont(24f));
        totalProfitVal.setHorizontalAlignment(SwingConstants.CENTER);

        // Use a panel to stack the profitTitle and totalProfitVal vertically
        JPanel profitTextPanel = new JPanel();
        profitTextPanel.setLayout(new FlowLayout(FlowLayout.LEFT, 0, 0));
        profitTextPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        profitTextPanel.add(profitTitle);
        UIUtilities.addHorizontalGap(profitTextPanel, 5); // Spacing between title and value
        profitTextPanel.add(totalProfitVal);
        profitTextPanel.setBorder(BorderFactory.createEmptyBorder(1,4,1,4));

        // Arrow label
        JLabel arrowLabel = new JLabel(OPEN_ICON);
        arrowLabel.setHorizontalAlignment(SwingConstants.CENTER);
        arrowLabel.setVerticalAlignment(SwingConstants.CENTER);
        arrowLabel.setPreferredSize(new Dimension(16, 16)); // Adjust size as needed

        // Add components to headerPanel
        headerPanel.add(profitTextPanel, BorderLayout.CENTER);
        headerPanel.add(arrowLabel, BorderLayout.EAST);

        // Create the sub-info panel
        subInfoPanel = buildSubInfoPanel();

        headerPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 70));
        profitAndSubInfoPanel.add(headerPanel);
        profitAndSubInfoPanel.add(subInfoPanel);

        // Mouse listener to handle expand/collapse and hover effects
        MouseAdapter headerMouseListener = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                boolean isExpanded = subInfoPanel.isVisible();
                subInfoPanel.setVisible(!isExpanded);
                arrowLabel.setIcon(isExpanded ? OPEN_ICON : CLOSE_ICON);
                log.debug("profit and sub info panel clicked");
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                headerPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR.brighter());
                profitTextPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR.brighter());
                headerPanel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                headerPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
                profitTextPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
                headerPanel.setCursor(Cursor.getDefaultCursor());
            }
        };

        // Add mouse listener to header components
        headerPanel.addMouseListener(headerMouseListener);
        totalProfitVal.addMouseListener(headerMouseListener);
        profitTitle.addMouseListener(headerMouseListener);

    }

    // called when:
    //
    // - time interval drop down changed (Swing EDT thread)
    // - session reset button pressed (Swing EDT thread)
    // - transaction processing downstream (ScheduledExecutorService)
    // - FlipTrackerV2 initialisation (ScheduledExecutorService)
    // - session stats updated (ScheduledExecutorService)
    // - plugin config changed (Client thread)
    // - page changed (Swing EDT thread)
    //
    public void refresh(boolean flipsMaybeChanged, boolean validLoginState) {
        if (!UIUtilities.ensureEdt(() -> refresh(flipsMaybeChanged, validLoginState))) return;
        lastValidState = validLoginState;
        boolean developer = config.developerLogging(); // read each refresh so the setting needs no restart
        profitSplitPanel.setVisible(developer);
        exportLogButton.setVisible(developer);
        if (!validLoginState) {
            totalProfitVal.setText("0 gp");
            roiVal.setText("-0.00%");
            flipsMadeVal.setText("0");
            sessionTimeVal.setText("00:00:00");
            hourlyProfitVal.setText("0 gp/hr");
            flipsPanel.removeAll();
            paginator.setTotalPages(1);
            setSessionStatsVisible(IntervalTimeUnit.SESSION.equals(intervalDropdown.getSelectedIntervalTimeUnit()));
            accountDropdown.setVisible(false);
            splitGeneration.incrementAndGet();
            profitSplitPanel.setResult(HorizonSplit.Result.empty());
            profitSplitPanel.setHourly(0, 0);
            notifySessionProfit(null);
            return;
        }

        accountDropdown.setSelectedAccountId(flipManager.getIntervalAccount());
        accountDropdown.setVisible(true);
        accountDropdown.refresh();

        SessionData sd = sessionManager.getCachedSessionData();
        Stats stats = flipManager.getIntervalStats();
        paginator.setTotalPages(1 + stats.flipsMade / 50);
        long s = System.nanoTime();
        if (flipsMaybeChanged) {
            flipsPanel.removeAll();
            flipManager.getPageFlips(paginator.getPageNumber(), 50)
                    .forEach(f -> flipsPanel.add(new FlipPanel(f, config, null)));
            // labels displayed to the user
            roiVal.setText(String.format("%.3f%%", stats.calculateRoi() * 100));
            roiVal.setForeground(UIUtilities.getProfitColor(stats.profit, config));
            flipsMadeVal.setText(String.format("%d", stats.flipsMade));
            totalProfitVal.setText(UIUtilities.formatProfit(stats.profit));
            totalProfitVal.setForeground(UIUtilities.getProfitColor(stats.profit, config));
            log.debug("populating flips took {}", formatDurationSince(s));
            if (developer) {
                refreshHorizonSplit();
            }
        }

        // 'Session time' and 'Hourly profit' should only be set if 'Session' is select in the dropdown
        if (IntervalTimeUnit.SESSION.equals(intervalDropdown.getSelectedIntervalTimeUnit())) {
            setSessionStatsVisible(true);
            long seconds = sd.durationMillis / 1000;
            float hoursFloat = (((float) seconds) / 3600.0f);
            long hourlyProfit = hoursFloat == 0 ? 0 : (long) (stats.profit / hoursFloat);
            String sessionTime = String.format("%02d:%02d:%02d", seconds / 3600, (seconds % 3600) / 60, seconds % 60);
            sessionTimeVal.setText(sessionTime);
            hourlyProfitVal.setText(UIUtilities.formatProfitWithoutGp(hourlyProfit) + " gp/hr");
            hourlyProfitVal.setForeground(UIUtilities.getProfitColor(hourlyProfit, config));
            profitSplitPanel.setHourly(hoursFloat, hourlyProfit);
        } else {
            setSessionStatsVisible(false);
            profitSplitPanel.setHourly(0, 0);
        }
        notifySessionProfit(sd);
    }

    private void notifySessionProfit(SessionData sd) {
        LongConsumer listener = sessionProfitListener;
        Consumer<SessionSummary> summaryListener = sessionSummaryListener;
        if (listener == null && summaryListener == null) {
            return;
        }
        long profit = 0;
        int flipsMade = 0;
        double hours = 0;
        if (sd != null) {
            Integer accountId = localAccounts.getAccountId(osrsLoginManager.getAccountHash());
            if (accountId != null) {
                Stats sessionStats = flipManager.calculateStats(sd.startTime, accountId);
                profit = sessionStats.profit;
                flipsMade = sessionStats.flipsMade;
                hours = sd.durationMillis / 3_600_000.0;
            }
        }
        if (listener != null) {
            listener.accept(profit);
        }
        if (summaryListener != null) {
            summaryListener.accept(new SessionSummary(profit, flipsMade, hours));
        }
    }

    /**
     * Works out the profit split by horizon for the flips on the panel, off the Swing thread: it reads the
     * suggestion log and the transactions. A newer call makes an older answer be dropped.
     */
    private void refreshHorizonSplit() {
        final long generation = splitGeneration.incrementAndGet();
        executorService.submit(() -> {
            try {
                // every closed or part-closed flip of the interval, with the log and transactions of its own account
                Map<Integer, List<FlipV2>> flipsByAccount = new HashMap<>();
                for (FlipV2 f : flipManager.getPageFlips(1, Integer.MAX_VALUE)) {
                    if (f.getClosedQuantity() > 0) {
                        flipsByAccount.computeIfAbsent(f.getAccountId(), k -> new ArrayList<>()).add(f);
                    }
                }
                HorizonSplit.Result total = HorizonSplit.Result.empty();
                for (Map.Entry<Integer, List<FlipV2>> entry : flipsByAccount.entrySet()) {
                    Long accountHash = localAccounts.getAccountHash(entry.getKey());
                    List<String> lines = accountHash == null ? new ArrayList<>() : suggestionLogger.readLogLines(accountHash);
                    List<Transaction> transactions = accountHash == null ? new ArrayList<>() : transactionManager.getTransactions(accountHash);
                    total.merge(HorizonSplit.split(lines, entry.getValue(), transactions));
                }
                SwingUtilities.invokeLater(() -> {
                    if (generation == splitGeneration.get()) {
                        profitSplitPanel.setResult(total);
                    }
                });
            } catch (RuntimeException e) {
                log.warn("could not work out the profit split by horizon", e);
            }
        });
    }

    private void setSessionStatsVisible(boolean visible) {
        subInfoPanel.getComponent(SESSION_TIME_ROW).setVisible(visible);
        subInfoPanel.getComponent(HOURLY_PROFIT_ROW).setVisible(visible);
    }

    /**
     * The recent-flips column. It follows the width of the scroll viewport, so a row never grows wider than the side
     * panel and a long detail line cannot push the profit off the right edge.
     */
    private static final class FlipsColumn extends JPanel implements Scrollable {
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
            return getParent() instanceof JViewport && getParent().getHeight() > getPreferredSize().height;
        }
    }
}
