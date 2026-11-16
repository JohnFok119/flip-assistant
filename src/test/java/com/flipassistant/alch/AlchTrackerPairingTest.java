package com.flipassistant.alch;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AlchTrackerPairingTest {

    @Test
    public void magicXpRiseRightAfterAClickCountsOneCastOfThatItem() {
        AlchTracker.CastPairer p = new AlchTracker.CastPairer();
        p.onAlchClick(1215, 100, 5_000);
        assertEquals(1215, p.onMagicXp(5_065, 101));
        // the same pending click is used up
        assertEquals(-1, p.onMagicXp(5_130, 102));
    }

    @Test
    public void aClickWithNoXpIsDroppedWhenItGetsTooOld() {
        AlchTracker.CastPairer p = new AlchTracker.CastPairer();
        p.onAlchClick(1215, 100, 5_000); // no runes: no XP comes
        assertEquals(-1, p.onMagicXp(5_030, 100 + AlchTracker.MAX_TICKS_BETWEEN_CLICK_AND_XP + 1)); // some other spell
    }

    @Test
    public void xpWithoutAClickIsNotACastAndTheLatestClickWins() {
        AlchTracker.CastPairer p = new AlchTracker.CastPairer();
        p.onAlchClick(1, 10, 100);
        assertEquals(-1, p.onMagicXp(100, 11)); // no rise
        p.onAlchClick(2, 12, 100);
        assertEquals(2, p.onMagicXp(165, 13));
        assertEquals(-1, p.onMagicXp(300, 14)); // a rise with nothing pending
    }

    @Test
    public void theFirstXpValueOnlySetsTheBaseline() {
        AlchTracker.CastPairer p = new AlchTracker.CastPairer();
        // login: RuneLite announces the current Magic XP; a stale click must not count it
        assertEquals(-1, p.onMagicXp(9_000, 1));
        p.onAlchClick(7, 50, 9_000);
        assertEquals(7, p.onMagicXp(9_065, 51));
    }

    @Test
    public void onlyTheCastOptionOfHighLevelAlchemyCounts() {
        String target = "<col=00ff00>High Level Alchemy</col><col=ffffff> -> <col=ff9040>Rune scimitar</col>";
        assertTrue(AlchTracker.isAlchCast("Cast", target, -1));
        assertFalse(AlchTracker.isAlchCast("Use", target, -1));
        assertFalse(AlchTracker.isAlchCast("Cast", "<col=00ff00>Low Level Alchemy</col> -> Rune scimitar", -1));
        assertFalse(AlchTracker.isAlchCast("Cast", null, -1));
        // the selected spell widget also identifies the spell, whatever the target text says
        assertTrue(AlchTracker.isAlchCast("Cast", "", net.runelite.api.gameval.InterfaceID.MagicSpellbook.HIGH_ALCHEMY));
    }
}
