package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The look settings of the Live graphs window (view, chart type, range, compact, the Customize panel), remembered per
 * account next to the pins. A plain holder: the window changes it on the Swing thread and {@link PinnedGraphs}
 * stores it. Reading a damaged or older file falls back to the defaults field by field.
 */
public final class LiveGraphSettings {

    public enum View {
        CARDS("Cards"), LIST("List"), WATCHLIST("Watchlist"), ALCH("High alch");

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

    private View view = View.CARDS;
    private ChartMode chartMode = ChartMode.LINE;
    private Range range = CardRanges.DEFAULT;
    private boolean compact;
    private final List<Column> order = new ArrayList<>(java.util.Arrays.asList(Column.values()));
    private final Set<Column> hidden = EnumSet.noneOf(Column.class);
    private boolean showSuggestion = true;
    private boolean showNextUp = true;
    private boolean showRecentlyFlipped = true;
    private boolean volumeBars = true;
    private boolean offerLine = true;
    private boolean suggestionFirst = true;
    /** The High alch tab's filters. A null scope means "not chosen yet": the window starts from the F2P setting. */
    private com.flipassistant.alch.AlchFilter.Scope alchScope;
    private long alchMinProfit = com.flipassistant.alch.AlchFilter.DEFAULT_MIN_PROFIT;
    private int alchMinVolume = com.flipassistant.alch.AlchFilter.DEFAULT_MIN_VOLUME;
    private boolean alchShowStale;

    public View getView() {
        return view;
    }

    public void setView(View view) {
        this.view = view == null ? View.CARDS : view;
    }

    public ChartMode getChartMode() {
        return chartMode;
    }

    public void setChartMode(ChartMode chartMode) {
        this.chartMode = chartMode == null ? ChartMode.LINE : chartMode;
    }

    public Range getRange() {
        return range;
    }

    public void setRange(Range range) {
        this.range = range == null ? CardRanges.DEFAULT : range;
    }

    public boolean isCompact() {
        return compact;
    }

    public void setCompact(boolean compact) {
        this.compact = compact;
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

    public boolean isShowSuggestion() {
        return showSuggestion;
    }

    public void setShowSuggestion(boolean v) {
        showSuggestion = v;
    }

    public boolean isShowNextUp() {
        return showNextUp;
    }

    public void setShowNextUp(boolean v) {
        showNextUp = v;
    }

    public boolean isShowRecentlyFlipped() {
        return showRecentlyFlipped;
    }

    public void setShowRecentlyFlipped(boolean v) {
        showRecentlyFlipped = v;
    }

    public boolean isVolumeBars() {
        return volumeBars;
    }

    public void setVolumeBars(boolean v) {
        volumeBars = v;
    }

    public boolean isOfferLine() {
        return offerLine;
    }

    public void setOfferLine(boolean v) {
        offerLine = v;
    }

    public boolean isSuggestionFirst() {
        return suggestionFirst;
    }

    public void setSuggestionFirst(boolean v) {
        suggestionFirst = v;
    }

    public com.flipassistant.alch.AlchFilter.Scope getAlchScope() {
        return alchScope;
    }

    public void setAlchScope(com.flipassistant.alch.AlchFilter.Scope v) {
        alchScope = v;
    }

    public long getAlchMinProfit() {
        return alchMinProfit;
    }

    public void setAlchMinProfit(long v) {
        alchMinProfit = v;
    }

    public int getAlchMinVolume() {
        return alchMinVolume;
    }

    public void setAlchMinVolume(int v) {
        alchMinVolume = Math.max(0, v);
    }

    public boolean isAlchShowStale() {
        return alchShowStale;
    }

    public void setAlchShowStale(boolean v) {
        alchShowStale = v;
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
        String alchScope;
        Long alchMinProfit;
        Integer alchMinVolume;
        Boolean alchShowStale;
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
        f.alchScope = alchScope == null ? null : alchScope.name();
        f.alchMinProfit = alchMinProfit;
        f.alchMinVolume = alchMinVolume;
        f.alchShowStale = alchShowStale;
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
        s.alchScope = parse(com.flipassistant.alch.AlchFilter.Scope.class, f.alchScope, null);
        s.alchMinProfit = f.alchMinProfit == null ? s.alchMinProfit : f.alchMinProfit;
        s.alchMinVolume = f.alchMinVolume == null ? s.alchMinVolume : Math.max(0, f.alchMinVolume);
        s.alchShowStale = f.alchShowStale != null && f.alchShowStale;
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
