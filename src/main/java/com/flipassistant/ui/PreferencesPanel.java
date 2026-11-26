package com.flipassistant.ui;

import com.flipassistant.controller.*;
import com.flipassistant.model.SuggestionPreferencesManager;
import com.flipassistant.rs.AccountSuggestionPreferencesRS;
import com.flipassistant.model.SuggestionManager;
import com.flipassistant.ui.components.ItemSearchMultiSelect;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.ui.ColorScheme;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.util.*;

import static com.flipassistant.ui.UIUtilities.*;
import java.util.List;

@Slf4j
@Singleton
public class PreferencesPanel extends JPanel {
    private static final Option[] MIN_PREDICTED_PROFIT_OPTIONS = new Option[]{
            new Option("Auto", null),
            new Option("20K", 20_000L),
            new Option("50K", 50_000L),
            new Option("100K", 100_000L),
            new Option("200K", 200_000L),
            new Option("500K", 500_000L),
            new Option("1M", 1_000_000L)
    };

    private static final Option[] MIN_MARGIN_OPTIONS = new Option[]{
            new Option("Off", 0.0),
            new Option("0.5%", 0.5),
            new Option("1%", 1.0),
            new Option("1.5%", 1.5),
            new Option("2%", 2.0),
            new Option("3%", 3.0),
            new Option("5%", 5.0)
    };

    private static final Option[] RESERVED_SLOTS_OPTIONS = new Option[]{
            new Option("Auto", null),
            new Option("0", 0),
            new Option("1", 1),
            new Option("2", 2),
            new Option("3", 3),
            new Option("4", 4),
            new Option("5", 5),
            new Option("6", 6),
            new Option("7", 7),
            new Option("8", 8)
    };

    private final SuggestionPreferencesManager preferencesManager;
    private final AccountSuggestionPreferencesRS accountPreferences;
    private final PreferencesToggleButton sellOnlyModeToggleButton;
    private final PreferencesToggleButton f2pOnlyModeToggleButton;
    private final ItemSearchMultiSelect blocklistDropdownPanel;
    private final JComboBox<String> profileSelector;
    private final JButton addProfileButton;
    private final JButton deleteProfileButton;
    private final JComboBox<Option> reservedSlotsDropdown;
    private final JPanel preferencesContent;
    private final JPanel loginPromptPanel;
    private final JComboBox<Option> minPredictedProfitDropdown;
    private final JComboBox<Option> minMarginDropdown;
    private boolean suppressMinMarginEvents;
    private boolean suppressProfileEvents;
    private boolean suppressGuardEvents;
    private final java.util.Map<com.flipassistant.engine.GuardModes.Guard, JComboBox<com.flipassistant.engine.GuardMode>>
            guardSelectors = new java.util.EnumMap<>(com.flipassistant.engine.GuardModes.Guard.class);
    private boolean suppressMinProfitEvents;
    private boolean suppressReservedSlotsEvents;

    @Inject
    public PreferencesPanel(
            SuggestionManager suggestionManager,
            SuggestionPreferencesManager preferencesManager,
            ItemController itemController,
            AccountSuggestionPreferencesRS accountPreferences) {
        super();
        this.preferencesManager = preferencesManager;
        this.accountPreferences = accountPreferences;

        blocklistDropdownPanel = new ItemSearchMultiSelect(
                () -> new HashSet<>(preferencesManager.blockedItems()),
                itemController::allItemIds,
                itemController::search,
                (bl) -> {
                    preferencesManager.setBlockedItems(bl);
                    suggestionManager.setSuggestionNeeded(true);
                },
                "Item blocklist...",
                SwingUtilities.getWindowAncestor(this));

        setLayout(new CardLayout());
        setBackground(ColorScheme.DARKER_GRAY_COLOR);
        setBorder(BorderFactory.createEmptyBorder(10, 15, 10, 15));

        preferencesContent = verticalPanel(ColorScheme.DARKER_GRAY_COLOR);

        JLabel preferencesTitle = new JLabel("Suggestion Settings");
        preferencesTitle.setForeground(Color.WHITE);
        preferencesTitle.setFont(preferencesTitle.getFont().deriveFont(Font.BOLD));
        preferencesTitle.setAlignmentX(Component.CENTER_ALIGNMENT);
        setFixedSize(preferencesTitle, MainPanel.CONTENT_WIDTH - 30, preferencesTitle.getPreferredSize().height);
        preferencesTitle.setHorizontalAlignment(SwingConstants.CENTER);
        preferencesContent.add(preferencesTitle);
        addVerticalGap(preferencesContent, 8);

        loginPromptPanel = darkPanel(new GridBagLayout(), ColorScheme.DARKER_GRAY_COLOR);
        JLabel loginPromptLabel = new JLabel("<html><center>Log in to the game<br>to alter suggestion settings.</center></html>");
        loginPromptLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
        loginPromptPanel.add(loginPromptLabel);

        add(preferencesContent, "preferences");
        add(loginPromptPanel, "login");

        // Profile selector panel
        JPanel profilePanel = transparentPanel(new BorderLayout());
        profilePanel.setBorder(BorderFactory.createEmptyBorder(0, 0, 5, 0));

        // Panel for dropdown and buttons
        JPanel profileControlPanel = new JPanel();
        profileControlPanel.setLayout(new BoxLayout(profileControlPanel, BoxLayout.X_AXIS));
        profileControlPanel.setOpaque(false);

        // Initialize profile model with default
        profileSelector = new JComboBox<>();
        setFixedSize(profileSelector, 160, 25);
        profileSelector.addActionListener(e -> {
            if (suppressProfileEvents) {
                return;
            }
            String selectedProfile = (String) profileSelector.getSelectedItem();
            if (selectedProfile != null && !selectedProfile.equals(preferencesManager.getCurrentProfile())) {
                preferencesManager.setCurrentProfile(selectedProfile);
                refresh();
            }
        });

        // Add button for creating new profiles
        addProfileButton = new JButton("+");
        setFixedSize(addProfileButton, 15, 25);
        addProfileButton.setToolTipText("Add new profile");
        addProfileButton.addActionListener(e -> {
            String newProfileName = JOptionPane.showInputDialog(
                    SwingUtilities.getWindowAncestor(this),
                    "Enter new profile name (must be valid file name):",
                    "New preferences profile",
                    JOptionPane.PLAIN_MESSAGE);
            if (newProfileName != null && !newProfileName.trim().isEmpty()) {
                newProfileName = newProfileName.trim();
                try {
                    preferencesManager.addProfile(newProfileName);
                    refresh();
                } catch (IOException ex) {
                    log.error("adding new profile: {}", newProfileName, ex);
                    JOptionPane.showMessageDialog(
                            SwingUtilities.getWindowAncestor(this),
                            "Error adding new profile: "+ ex.getMessage(),
                            "Add profile failed",
                            JOptionPane.WARNING_MESSAGE);
                }
            }
        });

        // Delete button for removing custom profiles
        deleteProfileButton = new JButton("-");
        setFixedSize(deleteProfileButton, 15, 25);
        deleteProfileButton.setToolTipText("Delete current profile");
        deleteProfileButton.addActionListener(e -> {
            String selectedProfile = (String) profileSelector.getSelectedItem();
            if (selectedProfile != null) {
                int result = JOptionPane.showConfirmDialog(
                        SwingUtilities.getWindowAncestor(this),
                        "Delete profile '" + selectedProfile + "'?",
                        "Delete Profile",
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.QUESTION_MESSAGE);
                if (result == JOptionPane.YES_OPTION) {
                    try {
                        preferencesManager.deleteSelectedProfile();
                        suppressProfileEvents = true;
                        try {
                            ((DefaultComboBoxModel<String>) profileSelector.getModel()).removeElement(selectedProfile);
                            profileSelector.setSelectedItem(preferencesManager.getCurrentProfile());
                        } finally {
                            suppressProfileEvents = false;
                        }
                    } catch (IOException ex) {
                        log.error("removing profile: {}", selectedProfile, ex);
                        JOptionPane.showMessageDialog(
                                SwingUtilities.getWindowAncestor(this),
                                "Error deleting profile: "+ ex.getMessage(),
                                "Remove profile failed",
                                JOptionPane.WARNING_MESSAGE);
                    }
                    refresh();
                }
            }
        });

        profileControlPanel.add(profileSelector);
        addHorizontalGap(profileControlPanel, 5);
        profileControlPanel.add(addProfileButton);
        addHorizontalGap(profileControlPanel, 2);
        profileControlPanel.add(deleteProfileButton);

        profilePanel.add(profileControlPanel, BorderLayout.LINE_START);
        preferencesContent.add(profilePanel);

        // Blocklist dropdown panel
        blocklistDropdownPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(5, 0, 5, 0),
                blocklistDropdownPanel.getBorder()));
        preferencesContent.add(blocklistDropdownPanel);

        // The "Enable holds" toggle is hidden: holds were a feature of the original plugin's server and the local engine has none.
        // It returns with the Long horizon. The stored buyAndHold field stays so saved profiles still load.

        // Sell-only mode toggle
        sellOnlyModeToggleButton = new PreferencesToggleButton("Disable sell-only mode", "Enable sell-only mode");
        preferencesContent.add(formRow("Sell-only mode", sellOnlyModeToggleButton));
        sellOnlyModeToggleButton.addItemListener(i -> {
            preferencesManager.setSellOnlyMode(sellOnlyModeToggleButton.isSelected());
            suggestionManager.setSuggestionNeeded(true);
        });
        addVerticalGap(preferencesContent, 3);

        // F2P-only mode toggle
        f2pOnlyModeToggleButton = new PreferencesToggleButton("Disable F2P-only mode",  "Enable F2P-only mode");
        preferencesContent.add(formRow("F2P-only mode", f2pOnlyModeToggleButton));
        f2pOnlyModeToggleButton.addItemListener(i -> {
            preferencesManager.setF2pOnlyMode(f2pOnlyModeToggleButton.isSelected());
            suggestionManager.setSuggestionNeeded(true);
        });

        // Min predicted profit
        minPredictedProfitDropdown = new JComboBox<>(new DefaultComboBoxModel<>(MIN_PREDICTED_PROFIT_OPTIONS));
        setFixedSize(minPredictedProfitDropdown, 75, 25);
        minPredictedProfitDropdown.addActionListener(e -> {
            if (suppressMinProfitEvents) {
                return;
            }
            Option option = (Option) minPredictedProfitDropdown.getSelectedItem();
            preferencesManager.setMinPredictedProfit(option == null || option.value == null ? null : option.value.longValue());
            suggestionManager.setSuggestionNeeded(true);
        });
        preferencesContent.add(formRow("Min. predicted profit", minPredictedProfitDropdown,
                "Skip buys that would make less than this in total. Auto = 0.2% of your total capital."));
        addVerticalGap(preferencesContent, 3);

        // Min margin %
        minMarginDropdown = new JComboBox<>(new DefaultComboBoxModel<>(MIN_MARGIN_OPTIONS));
        setFixedSize(minMarginDropdown, 75, 25);
        minMarginDropdown.addActionListener(e -> {
            if (suppressMinMarginEvents) {
                return;
            }
            Option option = (Option) minMarginDropdown.getSelectedItem();
            preferencesManager.setMinMarginPercent(option == null || option.value == null ? 0.0 : option.value.doubleValue());
            suggestionManager.setSuggestionNeeded(true);
        });
        preferencesContent.add(formRow("Min. margin %", minMarginDropdown,
                "Skip buys whose profit after tax is under this share of the buy price. Off = no minimum."));
        addVerticalGap(preferencesContent, 3);

        // Reserved slots
        reservedSlotsDropdown = new JComboBox<>(new DefaultComboBoxModel<>(RESERVED_SLOTS_OPTIONS));
        setFixedSize(reservedSlotsDropdown, 75, 25);
        reservedSlotsDropdown.addActionListener(e -> {
            if (suppressReservedSlotsEvents) {
                return;
            }
            Option option = (Option) reservedSlotsDropdown.getSelectedItem();
            preferencesManager.setReservedSlots(option == null || option.value == null ? null : option.value.intValue());
            suggestionManager.setSuggestionNeeded(true);
        });
        preferencesContent.add(formRow("Reserved slots", reservedSlotsDropdown,
                "GE slots kept free for your own trades. Flip Assistant never fills them. Auto = 0."));
        addVerticalGap(preferencesContent, 3);

        // Engine guards: one OFF / SHADOW / ON selector each. SHADOW logs what the guard would do and changes nothing.
        preferencesContent.add(new JLabel("Engine guards"));
        addVerticalGap(preferencesContent, 3);
        for (com.flipassistant.engine.GuardModes.Guard guard : com.flipassistant.engine.GuardModes.Guard.values()) {
            JComboBox<com.flipassistant.engine.GuardMode> selector =
                    new JComboBox<>(com.flipassistant.engine.GuardMode.values());
            setFixedSize(selector, 90, 25);
            selector.addActionListener(e -> {
                if (suppressGuardEvents) {
                    return;
                }
                preferencesManager.setGuardMode(guard, (com.flipassistant.engine.GuardMode) selector.getSelectedItem());
                suggestionManager.setSuggestionNeeded(true);
            });
            guardSelectors.put(guard, selector);
            preferencesContent.add(formRow(guard.name() + " " + guard.title, selector,
                    "OFF = unused. SHADOW = logged only, changes nothing. ON = acts on the suggestion. Default: "
                            + guard.defaultMode + "."));
            addVerticalGap(preferencesContent, 3);
        }

    }


    public void refresh() {
        if (!ensureEdt(this::refresh)) return;
        CardLayout layout = (CardLayout) getLayout();
        if (!accountPreferences.hasAccount()) {
            layout.show(this, "login");
            return;
        }
        layout.show(this, "preferences");
        sellOnlyModeToggleButton.setSelected(preferencesManager.isSellOnlyMode());
        f2pOnlyModeToggleButton.setSelected(preferencesManager.isF2pOnlyMode());
        syncReservedSlots(preferencesManager.getReservedSlots());
        syncMinPredictedProfit(preferencesManager.getMinPredictedProfit());
        syncMinMargin(preferencesManager.getMinMarginPercent());
        syncGuards(preferencesManager.getGuardModes());
        deleteProfileButton.setVisible(!preferencesManager.isDefaultProfileSelected());
        List<String> correctOptions = preferencesManager.getAvailableProfiles();
        DefaultComboBoxModel<String> model = (DefaultComboBoxModel<String>) profileSelector.getModel();
        model.removeAllElements();
        model.addAll(correctOptions);
        model.setSelectedItem(preferencesManager.getCurrentProfile());
    }

    private void syncMinPredictedProfit(Long value) {
        try {
            suppressMinProfitEvents = true;
            minPredictedProfitDropdown.setSelectedItem(findMinProfitOption(value));
        } finally {
            suppressMinProfitEvents = false;
        }
    }

    private void syncGuards(com.flipassistant.engine.GuardModes modes) {
        try {
            suppressGuardEvents = true;
            for (java.util.Map.Entry<com.flipassistant.engine.GuardModes.Guard,
                    JComboBox<com.flipassistant.engine.GuardMode>> e : guardSelectors.entrySet()) {
                e.getValue().setSelectedItem(modes.get(e.getKey()));
            }
        } finally {
            suppressGuardEvents = false;
        }
    }

    private void syncMinMargin(double value) {
        try {
            suppressMinMarginEvents = true;
            Option found = null;
            for (int i = 0; i < minMarginDropdown.getItemCount(); i++) {
                Option option = minMarginDropdown.getItemAt(i);
                if (option.value != null && Math.abs(option.value.doubleValue() - value) < 1e-9) {
                    found = option;
                }
            }
            minMarginDropdown.setSelectedItem(found != null ? found : minMarginDropdown.getItemAt(0));
        } finally {
            suppressMinMarginEvents = false;
        }
    }

    private void syncReservedSlots(Integer value) {
        try {
            suppressReservedSlotsEvents = true;
            reservedSlotsDropdown.setSelectedItem(findReservedSlotsOption(value));
        } finally {
            suppressReservedSlotsEvents = false;
        }
    }

    private Option findMinProfitOption(Long value) {
        for (int i = 0; i < minPredictedProfitDropdown.getItemCount(); i++) {
            Option option = minPredictedProfitDropdown.getItemAt(i);
            if (Objects.equals(option.value, value)) {
                return option;
            }
        }
        return minPredictedProfitDropdown.getItemAt(0);
    }

    private Option findReservedSlotsOption(Integer value) {
        for (int i = 0; i < reservedSlotsDropdown.getItemCount(); i++) {
            Option option = reservedSlotsDropdown.getItemAt(i);
            if (Objects.equals(option.value, value)) {
                return option;
            }
        }
        return reservedSlotsDropdown.getItemAt(0);
    }

    private static final class Option {
        private final String label;
        private final Number value;

        private Option(String label, Number value) {
            this.label = label;
            this.value = value;
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
