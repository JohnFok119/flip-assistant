package com.flipassistant.local;

import com.flipassistant.engine.SkipKey;
import com.flipassistant.model.Suggestion;

/**
 * What a skip does to the engine, shared by every way of skipping (the panel's Skip button and the keybind).
 * Whatever the suggestion type, the engine leaves that suggestion out for the skip cooldown and moves to the
 * next decision: a BUY leaves its item out of BUY candidates, a SELL its item's sell, a re-price or a cancel
 * that slot's re-price or cancel, a collect that slot's collect.
 */
public final class SkipAction {

    /** Where the skip goes; {@code EngineAdapter::skip} fits. */
    public interface Sink {
        void skip(SkipKey key, long nowSec);
    }

    private SkipAction() {
    }

    /** The engine-side key of what is on the card, or null when there is nothing to skip (no suggestion, WAIT). */
    public static SkipKey keyFor(Suggestion current) {
        if (current == null || current.getType() == null) {
            return null;
        }
        switch (current.getType()) {
            case BUY:
                return new SkipKey(com.flipassistant.engine.SuggestionType.BUY, current.getItemId(), -1);
            case SELL:
                return new SkipKey(com.flipassistant.engine.SuggestionType.SELL, current.getItemId(), -1);
            case MODIFY_BUY:
            case MODIFY_SELL:
                return new SkipKey(com.flipassistant.engine.SuggestionType.MODIFY, current.getItemId(), current.getBoxId());
            case ABORT:
                return new SkipKey(com.flipassistant.engine.SuggestionType.ABORT, current.getItemId(), current.getBoxId());
            case WAIT:
                // the UI shows a collect as a WAIT with the slot in boxId; a collect is about the slot, so item 0
                return current.isCollectNeeded()
                        ? new SkipKey(com.flipassistant.engine.SuggestionType.COLLECT, 0, current.getBoxId())
                        : null;
            default:
                return null;
        }
    }

    /** @return true when the suggestion was passed on to the sink */
    public static boolean recordSkip(Suggestion current, long nowSec, Sink sink) {
        SkipKey key = keyFor(current);
        if (key == null) {
            return false;
        }
        sink.skip(key, nowSec);
        return true;
    }
}
