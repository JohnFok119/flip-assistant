package com.flipassistant.ui.livegraphs;

import com.flipassistant.model.FlipV2;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which items the Live graphs window shows, and under which label. Pure logic.
 *
 * <p>The groups, in the order they are shown and in the order that wins a duplicate: Suggestion, Pinned,
 * Your offers, Recently flipped. An item appears once, in the first group that has it. Unpinning an item that
 * is also an offer, the suggestion or a recent flip therefore just moves it back to that group.
 */
public final class LiveGraphGroups {

    private LiveGraphGroups() {
    }

    public enum Group {
        SUGGESTION("Suggestion"),
        PINNED("Pinned"),
        OFFERS("Your offers"),
        RECENT("Recently flipped");

        public final String label;

        Group(String label) {
            this.label = label;
        }
    }

    /** One group header with its items, in display order. */
    public static final class Section {
        public final Group group;
        public final List<Integer> itemIds;

        Section(Group group, List<Integer> itemIds) {
            this.group = group;
            this.itemIds = itemIds;
        }
    }

    /** Recently flipped items come from the last this many seconds (3 hours). */
    public static final long RECENT_WINDOW_SECONDS = 3 * 3600L;
    /** At most this many recently flipped items. */
    public static final int RECENT_MAX = 8;

    /**
     * The sections to show, empty groups left out.
     *
     * @param pinned       pinned item ids, newest pin first
     * @param offerItems   item ids of the non-empty GE slots, by slot
     * @param suggestionId the current suggestion's item id, or 0 or less for none
     * @param recentItems  recently flipped item ids, newest first
     */
    public static List<Section> build(List<Integer> pinned, List<Integer> offerItems, int suggestionId,
                                      List<Integer> recentItems) {
        Set<Integer> seen = new HashSet<>();
        List<Section> out = new ArrayList<>();
        add(out, seen, Group.SUGGESTION, suggestionId > 0 ? List.of(suggestionId) : List.<Integer>of());
        add(out, seen, Group.PINNED, pinned);
        add(out, seen, Group.OFFERS, offerItems);
        add(out, seen, Group.RECENT, recentItems);
        return out;
    }

    private static void add(List<Section> out, Set<Integer> seen, Group group, List<Integer> ids) {
        List<Integer> items = new ArrayList<>();
        if (ids != null) {
            for (Integer id : ids) {
                if (id != null && id > 0 && seen.add(id)) {
                    items.add(id);
                }
            }
        }
        if (!items.isEmpty()) {
            out.add(new Section(group, items));
        }
    }

    /**
     * The items of the flips from the last 3 hours, newest first, each item once, at most 8. A flip's time is
     * its close time, or its open time while it is still open.
     */
    public static List<Integer> recentItems(List<FlipV2> flips, long nowSec) {
        List<FlipV2> recent = new ArrayList<>();
        if (flips != null) {
            for (FlipV2 f : flips) {
                if (f != null && !f.isDeleted() && f.getItemId() > 0 && timeOf(f) >= nowSec - RECENT_WINDOW_SECONDS) {
                    recent.add(f);
                }
            }
        }
        recent.sort(Comparator.comparingLong(LiveGraphGroups::timeOf).reversed());
        List<Integer> out = new ArrayList<>();
        for (FlipV2 f : recent) {
            if (!out.contains(f.getItemId())) {
                out.add(f.getItemId());
                if (out.size() == RECENT_MAX) {
                    break;
                }
            }
        }
        return out;
    }

    private static long timeOf(FlipV2 f) {
        return f.getClosedTime() > 0 ? f.getClosedTime() : f.getOpenedTime();
    }
}
