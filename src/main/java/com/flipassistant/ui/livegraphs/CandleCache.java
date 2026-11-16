package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Remembers the visible window and the candles built from one series for one range, so a tile, the open drawer and a
 * repaint all share one build. The series list is the one the window keeps per item (a new list when the data changes),
 * so the key is the list itself (identity), its size, its newest time and the range. Swing thread only.
 */
final class CandleCache {

    /** The most builds kept; one per item and range on screen is plenty. */
    static final int MAX_ENTRIES = 128;

    /** The points inside the range, and the candles built from them. */
    static final class Built {
        final List<Candles.Point> visible;
        final List<Candles.Candle> candles;

        Built(List<Candles.Point> visible, List<Candles.Candle> candles) {
            this.visible = visible;
            this.candles = candles;
        }
    }

    private static final class Key {
        final List<Candles.Point> source;
        final int size;
        final long newest;
        final Range range;

        Key(List<Candles.Point> source, Range range) {
            this.source = source;
            this.size = source.size();
            this.newest = source.isEmpty() ? 0 : source.get(source.size() - 1).time;
            this.range = range;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Key)) {
                return false;
            }
            Key k = (Key) o;
            return source == k.source && size == k.size && newest == k.newest && range == k.range;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(source) * 31 + size * 7 + range.hashCode();
        }
    }

    private final Map<Key, Built> entries = new LinkedHashMap<Key, Built>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Built> eldest) {
            return size() > MAX_ENTRIES;
        }
    };
    private int builds;

    /** The window and candles for this series and range; built once, then reused while the series stays the same. */
    Built get(List<Candles.Point> points, Range range) {
        Key key = new Key(points, range);
        Built b = entries.get(key);
        if (b == null) {
            List<Candles.Point> visible = ChartMath.window(points, range.seconds);
            b = new Built(visible, Candles.build(visible, Candles.candleSeconds(range)));
            entries.put(key, b);
            builds++;
        }
        return b;
    }

    /** How many times a build actually ran (for tests). */
    int builds() {
        return builds;
    }

    /** The cache every chart shares. */
    static final CandleCache SHARED = new CandleCache();
}
