package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;

import java.util.HashMap;
import java.util.Map;

/**
 * The time range of each card of the Live graphs window. A card's own choice is remembered per item for the session
 * (a card that goes away and comes back keeps it); "Set all" in the top bar gives every card one range and drops the
 * cards' own choices. Swing thread only.
 */
final class CardRanges {

    static final Range DEFAULT = Range.HOURS_6;

    private Range all = DEFAULT;
    private final Map<Integer, Range> own = new HashMap<>();

    /** The range of an item's card: its own choice, or the one "Set all" gave. */
    Range get(int itemId) {
        Range r = own.get(itemId);
        return r != null ? r : all;
    }

    /** One card's choice; the other cards stay as they are. */
    void set(int itemId, Range range) {
        own.put(itemId, range);
    }

    /** Every card, now and later, gets this range. */
    void setAll(Range range) {
        all = range;
        own.clear();
    }

    /** The range the last "Set all" gave (the top bar's highlighted button). */
    Range getAll() {
        return all;
    }
}
