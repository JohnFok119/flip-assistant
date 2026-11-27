package com.flipassistant.ui.livegraphs;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import lombok.Getter;
import lombok.Setter;

import java.util.*;

/**
 * The look settings of the Live graphs window (view, chart type, range, compact, the Customize panel), remembered per
 * account next to the pins. A plain holder: the window changes it on the Swing thread and {@link PinnedGraphs}
 * stores it. Reading a damaged or older file falls back to the defaults field by field.
 */
public final class LiveGraphSettings {

    public enum View {
        LIST("List");

        public final String label;

        View(String label) {
            this.label = label;
        }
    }

    public enum ChartMode {
        LINE("Line"), CANDLES("Candles");

        public final String label;

        ChartMode(String label) {
            this.label = label;
        }
    }

    /** The three groups of items, in the order the Cards view shows them by default. */
    public enum Column {
        ON_GE("On your GE"), PINNED("Pinned"), WATCHING("Watching");

        public final String label;

        Column(String label) {
            this.label = label;
        }
    }

    @Getter private View view = View.LIST;
    @Getter private ChartMode chartMode = ChartMode.LINE;
    @Getter private Range range = CardRanges.DEFAULT;
    @Getter @Setter private boolean compact;
    private final List<Column> order = new ArrayList<>(Arrays.asList(Column.values()));
    private final Set<Column> hidden = EnumSet.noneOf(Column.class);
    @Getter @Setter private boolean showSuggestion = true;
    @Getter @Setter private boolean showNextUp = true;
    @Getter @Setter private boolean showRecentlyFlipped = true;
    @Getter @Setter private boolean volumeBars = true;
    @Getter @Setter private boolean offerLine = true;
    @Getter @Setter private boolean suggestionFirst = true;

    public void setView(View view) {
        this.view = view == null ? View.LIST : view;
    }

    public void setChartMode(ChartMode chartMode) {
        this.chartMode = chartMode == null ? ChartMode.LINE : chartMode;
    }

    public void setRange(Range range) {
        this.range = range == null ? CardRanges.DEFAULT : range;
    }

    /** All three columns in the player's order. */
    public List<Column> getOrder() {
        return new ArrayList<>(order);
    }

    /** The columns to show, in the player's order. */
    public List<Column> visibleColumns() {
        List<Column> out = new ArrayList<>();
        for (Column c : order) {
            if (!hidden.contains(c)) {
                out.add(c);
            }
        }
        return out;
    }

    public boolean isShown(Column c) {
        return !hidden.contains(c);
    }

    public void setShown(Column c, boolean shown) {
        if (shown) {
            hidden.remove(c);
        } else {
            hidden.add(c);
        }
    }

    /** Moves a column one place earlier (-1) or later (+1); stays put at either end. */
    public void move(Column c, int delta) {
        int from = order.indexOf(c);
        int to = from + (delta < 0 ? -1 : 1);
        if (from < 0 || to < 0 || to >= order.size()) {
            return;
        }
        order.remove(from);
        order.add(to, c);
    }


    // ---------------------------------------------------------------- the file text

    /** What the file holds. Names are stored as text so an unknown value in the file cannot break reading. */
    private static final class FileContent {
        String view;
        String chartMode;
        String range;
        Boolean compact;
        List<String> order;
        List<String> hidden;
        Boolean showSuggestion;
        Boolean showNextUp;
        Boolean showRecentlyFlipped;
        Boolean volumeBars;
        Boolean offerLine;
        Boolean suggestionFirst;
    }

    public String encode(Gson gson) {
        FileContent f = new FileContent();
        f.view = view.name();
        f.chartMode = chartMode.name();
        f.range = range.name();
        f.compact = compact;
        f.order = new ArrayList<>();
        for (Column c : order) {
            f.order.add(c.name());
        }
        f.hidden = new ArrayList<>();
        for (Column c : hidden) {
            f.hidden.add(c.name());
        }
        f.showSuggestion = showSuggestion;
        f.showNextUp = showNextUp;
        f.showRecentlyFlipped = showRecentlyFlipped;
        f.volumeBars = volumeBars;
        f.offerLine = offerLine;
        f.suggestionFirst = suggestionFirst;
        return gson.toJson(f);
    }

    /** The settings in a file's text; the defaults for text that is empty or damaged, and per field for bad values. */
    public static LiveGraphSettings decode(Gson gson, String text) {
        LiveGraphSettings s = new LiveGraphSettings();
        if (text == null || text.trim().isEmpty()) {
            return s;
        }
        FileContent f;
        try {
            f = gson.fromJson(text, FileContent.class);
        } catch (JsonSyntaxException e) {
            return s;
        }
        if (f == null) {
            return s;
        }
        // the removed Cards, Watchlist and High alch pages: a saved view of one of them opens on the List
        s.view = parse(View.class, f.view, s.view);
        s.chartMode = parse(ChartMode.class, f.chartMode, s.chartMode);
        s.range = parse(Range.class, f.range, s.range);
        s.compact = f.compact != null && f.compact;
        if (f.order != null) {
            List<Column> read = new ArrayList<>();
            for (String name : f.order) {
                Column c = parse(Column.class, name, null);
                if (c != null && !read.contains(c)) {
                    read.add(c);
                }
            }
            for (Column c : Column.values()) { // a column missing from the file keeps its default place at the end
                if (!read.contains(c)) {
                    read.add(c);
                }
            }
            s.order.clear();
            s.order.addAll(read);
        }
        if (f.hidden != null) {
            for (String name : f.hidden) {
                Column c = parse(Column.class, name, null);
                if (c != null) {
                    s.hidden.add(c);
                }
            }
        }
        s.showSuggestion = f.showSuggestion == null || f.showSuggestion;
        s.showNextUp = f.showNextUp == null || f.showNextUp;
        s.showRecentlyFlipped = f.showRecentlyFlipped == null || f.showRecentlyFlipped;
        s.volumeBars = f.volumeBars == null || f.volumeBars;
        s.offerLine = f.offerLine == null || f.offerLine;
        s.suggestionFirst = f.suggestionFirst == null || f.suggestionFirst;
        return s;
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
        if (name == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
