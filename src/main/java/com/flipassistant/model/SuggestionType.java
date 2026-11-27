package com.flipassistant.model;

import java.util.Locale;

public enum SuggestionType {
    BUY,
    SELL,
    ABORT,
    MODIFY_BUY,
    MODIFY_SELL,
    WAIT;

    public String apiValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    @Override
    public String toString() {
        return apiValue();
    }

}
