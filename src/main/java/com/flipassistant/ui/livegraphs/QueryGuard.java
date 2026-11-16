package com.flipassistant.ui.livegraphs;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Tags each search query with a counter so an answer that arrives late is dropped: only the answer to the newest
 * query may be shown. Used by the type-ahead of the Live graphs window, whose ranking runs off the Swing thread.
 */
final class QueryGuard {

    private final AtomicLong latest = new AtomicLong();

    /** Starts a new query; every older query is stale from now on. Returns the new query's tag. */
    long next() {
        return latest.incrementAndGet();
    }

    /** True while no newer query has started since the one with this tag. */
    boolean isLatest(long tag) {
        return tag == latest.get();
    }
}
