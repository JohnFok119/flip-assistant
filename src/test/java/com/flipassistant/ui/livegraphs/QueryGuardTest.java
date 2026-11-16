package com.flipassistant.ui.livegraphs;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class QueryGuardTest {

    @Test
    public void theNewestQueryIsTheOnlyOneWhoseAnswerIsKept() {
        QueryGuard guard = new QueryGuard();
        long typed = guard.next();
        assertTrue(guard.isLatest(typed));

        long backspaced = guard.next();
        assertFalse("the answer to the older query is stale", guard.isLatest(typed));
        assertTrue(guard.isLatest(backspaced));
    }

    @Test
    public void aLateAnswerStaysStaleEvenAfterTheNewerOneArrived() {
        QueryGuard guard = new QueryGuard();
        long first = guard.next();
        long second = guard.next();
        long third = guard.next();

        // answers come back out of order: only the third may be shown
        assertFalse(guard.isLatest(second));
        assertTrue(guard.isLatest(third));
        assertFalse(guard.isLatest(first));
    }
}
