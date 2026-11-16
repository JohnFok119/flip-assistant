package com.flipassistant.local;

import com.flipassistant.engine.ReasonCode;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class EngineAdapterWaitMessageTest {

    @Test
    public void noFreeSlotSaysAllSlotsBusy() {
        assertEquals("All slots busy — waiting for offers to fill",
                EngineAdapter.messageFor(ReasonCode.WAIT_NO_FREE_SLOT));
    }

    @Test
    public void sellOnlySaysSellOnlyMode() {
        assertEquals("Sell-only mode: nothing to sell", EngineAdapter.messageFor(ReasonCode.WAIT_SELL_ONLY));
    }

    @Test
    public void noCandidateSaysNothingWorthFlipping() {
        assertEquals("Nothing worth flipping right now", EngineAdapter.messageFor(ReasonCode.NOTHING_TO_DO));
    }
}
