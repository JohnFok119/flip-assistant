package com.flipassistant.ui;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class UiScaleTest {

    @Test
    public void clamp_keepsTheScaleBetween75And200PercentInTenthSteps() {
        assertEquals(1.0, UiScale.clamp(1.0), 0.0001);
        assertEquals(1.2, UiScale.clamp(1.24), 0.0001);
        assertEquals(UiScale.MIN, UiScale.clamp(0.2), 0.0001);
        assertEquals(UiScale.MIN, UiScale.clamp(0.75), 0.0001);
        assertEquals(UiScale.MAX, UiScale.clamp(5.0), 0.0001);
        assertEquals(UiScale.DEFAULT, UiScale.clamp(Double.NaN), 0.0001);
    }

    @Test
    public void step_movesInTenthsAndStopsAtTheLimits() {
        assertEquals(1.1, UiScale.step(1.0, 1), 0.0001);
        assertEquals(0.9, UiScale.step(1.0, -1), 0.0001);
        assertEquals(1.0, UiScale.step(UiScale.step(1.0, 1), -1), 0.0001);
        // the floor 0.75 sits between 0.7 and 0.8: down from 0.8 reaches it, up from it gives 0.8
        assertEquals(UiScale.MIN, UiScale.step(0.8, -1), 0.0001);
        assertEquals(0.8, UiScale.step(UiScale.MIN, 1), 0.0001);
        assertEquals(UiScale.MIN, UiScale.step(UiScale.MIN, -3), 0.0001);
        assertEquals(UiScale.MAX, UiScale.step(1.9, 1), 0.0001);
        assertEquals(UiScale.MAX, UiScale.step(UiScale.MAX, 4), 0.0001);
        // ten steps in from the default end exactly on 2.0 (no float drift)
        double s = UiScale.DEFAULT;
        for (int i = 0; i < 10; i++) {
            s = UiScale.step(s, 1);
        }
        assertEquals(2.0, s, 0.0001);
    }

    @Test
    public void size_multipliesAndRoundsAndNeverGoesUnderOne() {
        assertEquals(16, UiScale.size(16, 1.0));
        assertEquals(24, UiScale.size(16, 1.5));
        assertEquals(20, UiScale.size(18, 1.1));
        assertEquals(12, UiScale.size(16, 0.75));
        assertEquals(1, UiScale.size(1, 0.75));
        assertEquals(1, UiScale.px(0, 2.0));
    }

    @Test
    public void label_isThePercentageShownInTheTopBar() {
        assertEquals("Zoom 120%", UiScale.label(1.2));
        assertEquals("Zoom 100%", UiScale.label(1.0));
        assertEquals("Zoom 75%", UiScale.label(UiScale.MIN));
    }

    @Test
    public void font_isTheOsrsFontAtTheScaledSize_andTheSmallOneOnlyAtTwelveOrLess() {
        java.awt.Font plain = UiScale.font(false, 18, 1.0);
        assertEquals(18f, plain.getSize2D(), 0.001f);
        assertEquals(net.runelite.client.ui.FontManager.getRunescapeFont().getFamily(), plain.getFamily());

        java.awt.Font bold = UiScale.font(true, 20, 1.5);
        assertEquals(30f, bold.getSize2D(), 0.001f);
        assertEquals(net.runelite.client.ui.FontManager.getRunescapeBoldFont().getFamily(), bold.getFamily());

        // 16 px at 75% is 12 px: the small OSRS font
        assertEquals(net.runelite.client.ui.FontManager.getRunescapeSmallFont(), UiScale.font(false, 16, UiScale.MIN));
    }
}
