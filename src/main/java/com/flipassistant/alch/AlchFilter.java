package com.flipassistant.alch;

import java.util.ArrayList;
import java.util.List;

/**
 * The High alch tab's list filters, applied in memory to the pool {@link AlchFinder#findAll} builds. Pure logic.
 * Defaults match the old finder (profit above 0, volume at least 1 an hour, fresh prices only) minus its top-20 cut.
 */
public final class AlchFilter {

    private AlchFilter() {
    }

    /** Which items to list. */
    public enum Scope {
        ALL("All"), MEMBERS("Members"), F2P("F2P");

        public final String label;

        Scope(String label) {
            this.label = label;
        }
    }

    public static final long DEFAULT_MIN_PROFIT = 1L;
    public static final int DEFAULT_MIN_VOLUME = 1;

    /** The four filters. Immutable. */
    public static final class Options {
        public final Scope scope;
        /** Lowest profit per cast to list; may be negative (break-even and XP alchs). */
        public final long minProfit;
        public final int minVolume;
        /** List rows whose price is over an hour old (or of unknown age) too. */
        public final boolean showStale;

        public Options(Scope scope, long minProfit, int minVolume, boolean showStale) {
            this.scope = scope == null ? Scope.ALL : scope;
            this.minProfit = minProfit;
            this.minVolume = Math.max(0, minVolume);
            this.showStale = showStale;
        }

        public static Options defaults(boolean f2pOnly) {
            return new Options(f2pOnly ? Scope.F2P : Scope.ALL, DEFAULT_MIN_PROFIT, DEFAULT_MIN_VOLUME, false);
        }

        public Options withScope(Scope s) {
            return new Options(s, minProfit, minVolume, showStale);
        }

        public Options withMinProfit(long v) {
            return new Options(scope, v, minVolume, showStale);
        }

        public Options withMinVolume(int v) {
            return new Options(scope, minProfit, v, showStale);
        }

        public Options withShowStale(boolean v) {
            return new Options(scope, minProfit, minVolume, v);
        }
    }

    /**
     * The scope the High alch list uses: F2P whenever the player is F2P (an F2P world or the F2P-only setting),
     * else the scope the player saved, else All. The saved scope is kept and comes back on a members world.
     */
    public static Scope scopeFor(Scope saved, boolean f2p) {
        return f2p ? Scope.F2P : saved != null ? saved : Scope.ALL;
    }

    /** The pool rows that pass every filter, in the pool's order. There is no cap on the count. */
    public static List<AlchFinder.Row> apply(List<AlchFinder.Row> pool, Options o) {
        List<AlchFinder.Row> out = new ArrayList<>();
        if (pool == null) {
            return out;
        }
        for (AlchFinder.Row r : pool) {
            if (o.scope == Scope.F2P && r.members || o.scope == Scope.MEMBERS && !r.members) {
                continue;
            }
            if (r.profitPerCast < o.minProfit || r.hourlyVolume < o.minVolume) {
                continue;
            }
            if (!o.showStale && !AlchFinder.isFresh(r)) {
                continue;
            }
            out.add(r);
        }
        return out;
    }
}
