package com.flipassistant.ui.livegraphs;

import com.flipassistant.alch.AlchFinder;
import com.flipassistant.model.ItemIdName;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The High alch search box's filter. Pure logic, in memory. It reuses {@link ItemSearch}'s name matching (exact,
 * starts with, a word starts with, contains; case-insensitive) without its fuzzy fill-up, so a row list never
 * shows loose near misses.
 */
final class AlchSearch {

    private AlchSearch() {
    }

    /** The pool rows whose name matches the query, best name match first. An empty query gives an empty list. */
    static List<AlchFinder.Row> filter(String query, List<AlchFinder.Row> pool) {
        List<AlchFinder.Row> out = new ArrayList<>();
        if (query == null || query.trim().isEmpty() || pool == null || pool.isEmpty()) {
            return out;
        }
        Map<Integer, AlchFinder.Row> byId = new HashMap<>();
        List<ItemIdName> items = new ArrayList<>();
        for (AlchFinder.Row row : pool) {
            if (byId.putIfAbsent(row.itemId, row) == null) {
                items.add(new ItemIdName(row.itemId, row.name));
            }
        }
        for (ItemIdName hit : ItemSearch.rank(query, items, items.size(), null)) {
            out.add(byId.get(hit.getItemId()));
        }
        return out;
    }

    /** What the table shows: the normal top list when the query is blank, else the matches from the full pool. */
    static List<AlchFinder.Row> view(String query, List<AlchFinder.Row> top, List<AlchFinder.Row> pool) {
        if (query == null || query.trim().isEmpty()) {
            return top;
        }
        return filter(query, pool);
    }
}
