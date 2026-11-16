package com.flipassistant.ui.flipsdialog;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.model.AccountAggregate;
import com.flipassistant.model.FlipManager;
import com.flipassistant.model.LocalAccounts;
import com.flipassistant.ui.components.IntervalDropdown;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.ui.ColorScheme;

import javax.inject.Named;
import javax.swing.*;
import java.awt.*;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

@Slf4j
public class AccountsAggregatePanel extends JPanel {

    private static final NumberFormat GP_FORMAT = NumberFormat.getNumberInstance(Locale.US);
    private static final String[] COLUMN_NAMES = {
            "Account", "Number of flips", "Biggest loss", "Biggest win", "Total profit"
    };

    // dependencies
    // ui components
    private final PaginatedTablePanel<AccountAggregate> tablePanel;

    // state
    private final AccountsAggregateFilterSort sortAndFilter;

    public AccountsAggregatePanel(LocalAccounts localAccounts,
                                  @Named("flipAssistantExecutor") ExecutorService executorService,
                                  FlipAssistantConfig config,
                                  FlipManager flipManager) {

        setLayout(new BorderLayout());
        setBackground(ColorScheme.DARK_GRAY_COLOR);

        // Initialize sort and filter
        tablePanel = new PaginatedTablePanel<>(COLUMN_NAMES, this::toRow);
        sortAndFilter = new AccountsAggregateFilterSort(flipManager, localAccounts,
                tablePanel::setRows, tablePanel::setSpinnerVisible, executorService);

        // Create top panel with all controls
        IntervalDropdown timeIntervalDropdown = DialogUi.intervalDropdown(sortAndFilter::setInterval);
        tablePanel.leftControls().add(timeIntervalDropdown);

        // Enable built-in table sorting
        tablePanel.enableBuiltInSorting();

        // Apply renderers
        // Center align for count column
        tablePanel.centerColumns(1); // Number of flips

        // Custom renderer for money columns
        tablePanel.moneyColumns(GP_FORMAT, 2, 3); // Biggest loss, Biggest win

        // Custom renderer for profit columns (with color)
        tablePanel.profitColumns(GP_FORMAT, config, 4); // Total profit (with color)

        add(tablePanel, BorderLayout.CENTER);
    }

    private Object[] toRow(AccountAggregate aggregate) {
        return new Object[]{
                aggregate.getAccountName(),
                aggregate.getNumberOfFlips(),
                aggregate.getBiggestLoss(),
                aggregate.getBiggestWin(),
                aggregate.getTotalProfit(),
        };
    }

    public void onTabShown() {
        sortAndFilter.reloadAggregates(true);
    }
}
