package com.flipassistant.ui.livegraphs;

import com.flipassistant.prices.PriceStore;
import com.flipassistant.ui.graph.DataManager;

/**
 * The fetched price series of one item in the Live graphs window. The views draw from it; it holds no Swing parts.
 *
 * <p>Swing thread only. The window feeds it data; the holder fetches nothing itself.
 */
final class SeriesHolder {

    private final int itemId;
    private String name;
    private DataManager data;

    /** When the series was last fetched, in ms; 0 when never. Set by the window. */
    long fetchedAtMs;
    boolean loading;

    SeriesHolder(int itemId, String name) {
        this.itemId = itemId;
        this.name = name;
    }

    int getItemId() {
        return itemId;
    }

    String getName() {
        return name;
    }

    /** The fetched series, or null before the first answer. */
    DataManager data() {
        return data;
    }

    boolean hasData() {
        return data != null;
    }

    /** Keeps a freshly fetched series (and the name it came with, when it has one). */
    void setData(String newName, DataManager dm) {
        this.data = dm;
        if (newName != null) {
            this.name = newName;
        }
    }

    /** Moves the series between fetches: appends the newest /latest point when it is newer than the last. */
    void tick(PriceStore.Latest latest) {
        if (data != null) {
            LiveGraphData.appendLatest(data, latest);
        }
    }
}
