package com.flipassistant.ui.livegraphs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Pure: which item goes in which Cards column. */
public final class CardColumns {

    private CardColumns() {
    }

    /**
     * The three columns' items. On your GE takes the offers, Pinned the pins, Watching the suggestion and the recently
     * flipped items. The Customize switches for the suggestion and recent flips drop those items.
     */
    public static Map<LiveGraphSettings.Column, List<Integer>> assign(List<LiveGraphGroups.Section> sections,
                                                                      LiveGraphSettings settings) {
        Map<LiveGraphSettings.Column, List<Integer>> out = new EnumMap<>(LiveGraphSettings.Column.class);
        for (LiveGraphSettings.Column c : LiveGraphSettings.Column.values()) {
            out.put(c, new ArrayList<>());
        }
        for (LiveGraphGroups.Section s : sections) {
            switch (s.group) {
                case OFFERS:
                    out.get(LiveGraphSettings.Column.ON_GE).addAll(s.itemIds);
                    break;
                case PINNED:
                    out.get(LiveGraphSettings.Column.PINNED).addAll(s.itemIds);
                    break;
                case SUGGESTION:
                    if (settings.isShowSuggestion()) {
                        out.get(LiveGraphSettings.Column.WATCHING).addAll(s.itemIds);
                    }
                    break;
                default:
                    if (settings.isShowRecentlyFlipped()) {
                        out.get(LiveGraphSettings.Column.WATCHING).addAll(s.itemIds);
                    }
                    break;
            }
        }
        return out;
    }
}
