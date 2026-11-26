package com.flipassistant.prices;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** A failed /mapping is retried after 60 s, doubling per consecutive failure, capped at 900 s. */
public class PricePollerMappingRetryTest {

    @Test
    public void firstFailureRetriesAfterOneMinute() {
        assertEquals(60, PricePoller.mappingRetryDelaySeconds(1));
    }

    @Test
    public void eachConsecutiveFailureDoublesTheDelay() {
        assertEquals(120, PricePoller.mappingRetryDelaySeconds(2));
        assertEquals(240, PricePoller.mappingRetryDelaySeconds(3));
        assertEquals(480, PricePoller.mappingRetryDelaySeconds(4));
    }

    @Test
    public void theDelayIsCappedAtFifteenMinutes() {
        assertEquals(900, PricePoller.mappingRetryDelaySeconds(5));
        assertEquals(900, PricePoller.mappingRetryDelaySeconds(50));
        assertEquals(900, PricePoller.mappingRetryDelaySeconds(Integer.MAX_VALUE));
    }
}
