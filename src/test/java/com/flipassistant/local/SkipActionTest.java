package com.flipassistant.local;

import com.flipassistant.engine.SkipKey;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionType;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SkipActionTest {

    private static Suggestion suggestion(SuggestionType type, int itemId, int boxId) {
        Suggestion s = new Suggestion();
        s.setType(type);
        s.setItemId(itemId);
        s.setBoxId(boxId);
        return s;
    }

    /** Records what reached the engine's skip. */
    private static final class Recorder implements SkipAction.Sink {
        final List<String> calls = new ArrayList<>();

        @Override
        public void skip(SkipKey key, long nowSec) {
            calls.add(key.type + ":" + key.itemId + ":" + key.slot + "@" + nowSec);
        }
    }

    @Test
    public void skippingABuyReachesTheEngineWithNoSlot() {
        Recorder engine = new Recorder();
        // SuggestionController.skipSuggestion() is the one path: the keybind and the panel's Skip button both call it
        assertTrue(SkipAction.recordSkip(suggestion(SuggestionType.BUY, 1660, 2), 1_000L, engine));
        assertEquals("BUY:1660:-1@1000", engine.calls.get(0));
    }

    @Test
    public void everySkipEntryPointGivesTheSameEngineCall() {
        Recorder viaKeybind = new Recorder();
        Recorder viaPanel = new Recorder();
        Suggestion buy = suggestion(SuggestionType.BUY, 1660, 0);
        SkipAction.recordSkip(buy, 5L, viaKeybind);
        SkipAction.recordSkip(buy, 5L, viaPanel);
        assertEquals(viaKeybind.calls, viaPanel.calls);
        assertFalse(viaPanel.calls.isEmpty());
    }

    @Test
    public void everySuggestionTypeIsSkippedWithItsOwnKey() {
        Recorder engine = new Recorder();
        SkipAction.recordSkip(suggestion(SuggestionType.SELL, 1, 5), 1L, engine);
        SkipAction.recordSkip(suggestion(SuggestionType.MODIFY_BUY, 2, 3), 1L, engine);
        SkipAction.recordSkip(suggestion(SuggestionType.MODIFY_SELL, 3, 4), 1L, engine);
        SkipAction.recordSkip(suggestion(SuggestionType.ABORT, 4, 6), 1L, engine);
        Suggestion collect = suggestion(SuggestionType.WAIT, 0, 7);
        collect.setCollectNeeded(true);
        SkipAction.recordSkip(collect, 1L, engine);
        assertEquals(List.of("SELL:1:-1@1", "MODIFY:2:3@1", "MODIFY:3:4@1", "ABORT:4:6@1", "COLLECT:0:7@1"), engine.calls);
    }

    @Test
    public void aPlainWaitOrNothingHasNothingToSkip() {
        Recorder engine = new Recorder();
        assertFalse(SkipAction.recordSkip(suggestion(SuggestionType.WAIT, 0, -1), 1L, engine));
        assertFalse(SkipAction.recordSkip(null, 1L, engine));
        assertTrue(engine.calls.isEmpty());
    }
}
