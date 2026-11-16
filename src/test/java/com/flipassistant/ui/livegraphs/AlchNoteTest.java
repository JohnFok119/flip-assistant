package com.flipassistant.ui.livegraphs;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AlchNoteTest {

    @Test
    public void profitEach_isAlchValueMinusBuyPriceMinusNatureRune() {
        // buy at 1,000 + 1, nature rune 100: 1,500 - 1,001 - 100
        assertEquals(Long.valueOf(399), AlchNote.profitEach(1500, 1000L, 100L));
    }

    @Test
    public void profitEach_canBeNegative() {
        assertEquals(Long.valueOf(-101), AlchNote.profitEach(1000, 1000L, 100L));
    }

    @Test
    public void profitEach_isNullWhenAnyInputIsNull() {
        assertNull(AlchNote.profitEach(null, 1000L, 100L));
        assertNull(AlchNote.profitEach(1500, null, 100L));
        assertNull(AlchNote.profitEach(1500, 1000L, null));
    }

    @Test
    public void beatsFlip_trueWhenAlchIsHigher() {
        assertTrue(AlchNote.beatsFlip(400L, 300L));
    }

    @Test
    public void beatsFlip_falseWhenAlchIsLowerOrEqual() {
        assertFalse(AlchNote.beatsFlip(300L, 400L));
        assertFalse(AlchNote.beatsFlip(300L, 300L));
    }

    @Test
    public void beatsFlip_falseWhenAlchLosesMoney() {
        assertFalse(AlchNote.beatsFlip(0L, -50L));
        assertFalse(AlchNote.beatsFlip(-10L, -50L));
        assertFalse(AlchNote.beatsFlip(null, 10L));
    }

    @Test
    public void beatsFlip_trueWhenFlipUnknownAndAlchProfits() {
        assertTrue(AlchNote.beatsFlip(5L, null));
        assertFalse(AlchNote.beatsFlip(null, null));
    }

    @Test
    public void chipText_showsTheProfitWithEa() {
        assertEquals("ALCH +1,234 ea", AlchNote.chipText(1234));
    }

    @Test
    public void tooltip_namesBothProfits() {
        assertEquals("High alch makes +1,234 gp each; flipping makes +567 gp each", AlchNote.tooltip(1234, 567L));
        assertEquals("High alch makes +1,234 gp each; flipping makes -20 gp each", AlchNote.tooltip(1234, -20L));
        assertEquals("High alch makes +1,234 gp each; flipping has no margin", AlchNote.tooltip(1234, null));
    }
}
