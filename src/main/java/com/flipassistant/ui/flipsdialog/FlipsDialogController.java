package com.flipassistant.ui.flipsdialog;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.controller.ItemController;
import com.flipassistant.model.*;
import com.flipassistant.ui.livegraphs.LiveGraphsWindow;
import com.google.inject.name.Named;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.LinkBrowser;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.*;
import java.awt.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;

@Slf4j
@Singleton
public class FlipsDialogController {

    private final ItemController itemController;
    private final FlipManager flipsManager;
    private final ExecutorService executorService;
    private final LocalAccounts localAccounts;
    private final FlipAssistantConfig config;
    private final TransactionManager transactionManager;
    private final OsrsLoginManager osrsLoginManager;
    private final SuggestionManager suggestionManager;
    private final ClientThread clientThread;
    private final LiveGraphsWindow liveGraphsWindow;

    private JTabbedPane tabbedPane;
    private JDialog dialog;
    private FlipsPanel flipsPanel;

    @Inject
    public FlipsDialogController(
            @Named("flipAssistantExecutor") ScheduledExecutorService executorService,
            ItemController itemController,
            FlipManager flipsManager,
            LocalAccounts localAccounts,
            FlipAssistantConfig config,
            TransactionManager transactionManager,
            OsrsLoginManager osrsLoginManager,
            SuggestionManager suggestionManager,
            ClientThread clientThread,
            LiveGraphsWindow liveGraphsWindow) {
        this.itemController = itemController;
        this.flipsManager = flipsManager;
        this.executorService = executorService;
        this.localAccounts = localAccounts;
        this.config = config;
        this.transactionManager = transactionManager;
        this.osrsLoginManager = osrsLoginManager;
        this.suggestionManager = suggestionManager;
        this.clientThread = clientThread;
        this.liveGraphsWindow = liveGraphsWindow;
    }

    public void initDialog(Window windowAncestor) {
        SwingUtilities.invokeLater(() -> {
            tabbedPane = new JTabbedPane();
            tabbedPane.setBackground(ColorScheme.DARK_GRAY_COLOR);

            flipsPanel = new FlipsPanel(flipsManager, itemController, localAccounts,
                    executorService, config, transactionManager);
            ItemAggregatePanel itemsPanel = new ItemAggregatePanel(flipsManager, itemController,
                    localAccounts, executorService, config);
            AccountsAggregatePanel accountsPanel = new AccountsAggregatePanel(localAccounts,
                    executorService, config, flipsManager);
            ProfitPanel profitPanel = new ProfitPanel(flipsManager, executorService, localAccounts, config);
            TransactionsPanel transactionsPanel = new TransactionsPanel(localAccounts, itemController,
                    executorService, transactionManager, osrsLoginManager, config, flipsManager);
            tabbedPane.addTab("Flips", flipsPanel);
            tabbedPane.addTab("Items", itemsPanel);
            tabbedPane.addTab("Accounts", accountsPanel);
            tabbedPane.addTab("Profit graph", profitPanel);
            tabbedPane.addTab("Transactions", transactionsPanel);


            JDialog dialog = new JDialog(windowAncestor);
            dialog.setTitle("Flip Assistant");
            dialog.setResizable(true);
            dialog.setMinimumSize(new Dimension(800, 600));


            tabbedPane.addChangeListener(e -> {
                int selectedIndex = tabbedPane.getSelectedIndex();
                switch (selectedIndex) {
                    case 0:
                        flipsPanel.onTabShown();
                        break;
                    case 1:
                        itemsPanel.onTabShown();
                        break;
                    case 2:
                        accountsPanel.onTabShown();
                        break;
                    case 3:
                        profitPanel.refreshGraph(true);
                        break;
                    case 4:
                        transactionsPanel.loadTransactionsIfNeeded();
                        break;
                }
            });
            dialog.setContentPane(tabbedPane);

            GraphicsEnvironment env = GraphicsEnvironment.getLocalGraphicsEnvironment();
            Rectangle bounds = env.getMaximumWindowBounds(); // Excludes taskbar
            dialog.setSize(bounds.width, bounds.height);
            dialog.setLocation(bounds.x, bounds.y);

            this.dialog = dialog;
            dialog.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
            dialog.setModalityType(Dialog.ModalityType.MODELESS);
            dialog.setVisible(false);
        });
    }

    public void openSuggestionPriceGraph() {
        Suggestion suggestion = suggestionManager.getSuggestion();
        FlipAssistantConfig.PriceGraphWebsite website = config.priceGraphWebsite();
        if (website == null || website == FlipAssistantConfig.PriceGraphWebsite.FLIP_ASSISTANT) {
            if (suggestion != null && !suggestion.isWaitSuggestion()) {
                liveGraphsWindow.showItem(suggestion.getItemId());
            } else {
                liveGraphsWindow.open();
            }
            return;
        }

        if (suggestion == null || suggestion.isWaitSuggestion()) {
            return;
        }
        String url = config.priceGraphWebsite().getUrl(suggestion.getName(), suggestion.getItemId());
        LinkBrowser.browse(url);
    }

    public void showFlipsTab() {
        if (dialog == null) {
            return; // not built yet, or disposed by shutDown
        }
        // selecting a tab that is already selected fires no change event, so refresh the flips here
        if (tabbedPane.getSelectedIndex() == 0) {
            flipsPanel.onTabShown();
        } else {
            tabbedPane.setSelectedIndex(0);
        }
        dialog.setVisible(true);
    }

    /** Hides and disposes the dialog so a re-enabled plugin does not leave a second one behind. */
    public void dispose() {
        Runnable close = () -> {
            JDialog d = dialog;
            if (d != null) {
                d.setVisible(false);
                d.dispose();
                dialog = null;
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            close.run();
        } else {
            SwingUtilities.invokeLater(close);
        }
    }
}
