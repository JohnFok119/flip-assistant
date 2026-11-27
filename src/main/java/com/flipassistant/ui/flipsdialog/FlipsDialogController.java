package com.flipassistant.ui.flipsdialog;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.controller.ItemController;
import com.flipassistant.model.*;
import com.flipassistant.ui.livegraphs.LiveGraphsWindow;
import com.google.inject.name.Named;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.LinkBrowser;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.*;
import java.awt.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;

@Singleton
public class FlipsDialogController {

    private final ItemController itemController;
    private final FlipManager flipsManager;
    private final ExecutorService executorService;
    private final LocalAccounts localAccounts;
    private final FlipAssistantConfig config;
    private final TransactionManager transactionManager;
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
            SuggestionManager suggestionManager,
            ClientThread clientThread,
            LiveGraphsWindow liveGraphsWindow) {
        this.itemController = itemController;
        this.flipsManager = flipsManager;
        this.executorService = executorService;
        this.localAccounts = localAccounts;
        this.config = config;
        this.transactionManager = transactionManager;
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
            tabbedPane.addTab("Flips", flipsPanel);


            JDialog dialog = new JDialog(windowAncestor);
            dialog.setTitle("Flip Assistant");
            dialog.setResizable(true);
            dialog.setMinimumSize(new Dimension(800, 600));


            tabbedPane.addChangeListener(e -> {
                if (tabbedPane.getSelectedIndex() == 0) {
                    flipsPanel.onTabShown();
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
