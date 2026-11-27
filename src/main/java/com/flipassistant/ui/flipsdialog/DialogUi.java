package com.flipassistant.ui.flipsdialog;

import com.flipassistant.model.IntervalTimeUnit;
import com.flipassistant.ui.components.AccountDropdown;
import com.flipassistant.ui.components.IntervalDropdown;

import javax.swing.*;
import java.awt.*;
import java.util.Map;
import java.util.function.*;

final class DialogUi {
    private DialogUi() {
    }

    static IntervalDropdown intervalDropdown(BiConsumer<IntervalTimeUnit, Integer> onIntervalChanged) {
        IntervalDropdown dropdown = new IntervalDropdown(onIntervalChanged, IntervalDropdown.ALL_TIME, false);
        dropdown.setPreferredSize(new Dimension(150, dropdown.getPreferredSize().height));
        dropdown.setToolTipText("Select time interval");
        return dropdown;
    }

    static AccountDropdown accountDropdown(Supplier<Map<String, Integer>> accountsGetter, Consumer<Integer> onAccountChanged) {
        AccountDropdown dropdown = new AccountDropdown(accountsGetter, onAccountChanged, AccountDropdown.ALL_ACCOUNTS_DROPDOWN_OPTION);
        dropdown.setPreferredSize(new Dimension(120, dropdown.getPreferredSize().height));
        dropdown.setToolTipText("Select account");
        return dropdown;
    }
}
