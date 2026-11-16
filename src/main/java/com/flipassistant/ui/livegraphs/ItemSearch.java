package com.flipassistant.ui.livegraphs;

import com.flipassistant.model.ItemIdName;
import com.flipassistant.ui.FuzzySearchScorer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The type-ahead ranking of the Live graphs search box. Pure logic.
 *
 * <p>Best first: the exact name, then names that start with the text, then names with a word that starts with
 * it, then names that contain it. Inside one of those the shorter name comes first, then alphabetical. Only when
 * fewer than the wanted number of items match like that, the fuzzy scorer fills up with near misses.
 */
public final class ItemSearch {

    private ItemSearch() {
    }

    private static final double FUZZY_MIN_SCORE = 0.0;

    public static List<ItemIdName> rank(String query, Collection<ItemIdName> items, int limit, FuzzySearchScorer scorer) {
        String q = normalize(query);
        List<ItemIdName> out = new ArrayList<>();
        if (q.isEmpty() || items == null || limit <= 0) {
            return out;
        }
        List<Scored> direct = new ArrayList<>();
        List<ItemIdName> rest = new ArrayList<>();
        for (ItemIdName item : items) {
            if (item == null || item.getName() == null || item.getItemId() == null) {
                continue;
            }
            int tier = tierOf(q, normalize(item.getName()));
            if (tier < 0) {
                rest.add(item);
            } else {
                direct.add(new Scored(item, tier, 0));
            }
        }
        direct.sort(Comparator.<Scored>comparingInt(s -> s.tier)
                .thenComparingInt(s -> s.item.getName().length())
                .thenComparing(s -> s.item.getName().toLowerCase(Locale.ROOT))
                .thenComparingInt(s -> s.item.getItemId()));
        for (Scored s : direct) {
            if (out.size() == limit) {
                return out;
            }
            out.add(s.item);
        }
        if (scorer != null && out.size() < limit) {
            List<Scored> fuzzy = new ArrayList<>();
            for (ItemIdName item : rest) {
                double score = scorer.score(q, item.getName());
                if (score > FUZZY_MIN_SCORE) {
                    fuzzy.add(new Scored(item, 4, score));
                }
            }
            fuzzy.sort(Comparator.<Scored>comparingDouble(s -> -s.score)
                    .thenComparingInt(s -> s.item.getName().length())
                    .thenComparingInt(s -> s.item.getItemId()));
            for (Scored s : fuzzy) {
                if (out.size() == limit) {
                    break;
                }
                out.add(s.item);
            }
        }
        return out;
    }

    private static final class Scored {
        final ItemIdName item;
        final int tier;
        final double score;

        Scored(ItemIdName item, int tier, double score) {
            this.item = item;
            this.tier = tier;
            this.score = score;
        }
    }

    /** 0 exact, 1 starts with, 2 a word starts with, 3 contains, -1 no direct match. */
    static int tierOf(String q, String name) {
        if (name.equals(q)) {
            return 0;
        }
        if (name.startsWith(q)) {
            return 1;
        }
        if (name.contains(" " + q)) {
            return 2;
        }
        return name.contains(q) ? 3 : -1;
    }

    private static String normalize(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replace('-', ' ');
    }
}
