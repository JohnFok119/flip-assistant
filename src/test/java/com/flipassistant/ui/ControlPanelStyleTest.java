package com.flipassistant.ui;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ControlPanelStyleTest
{
    @Test
    public void shortTimeframesAreQuick()
    {
        assertTrue(ControlPanel.isQuick(1));
        assertTrue(ControlPanel.isQuick(5));
        assertTrue(ControlPanel.isQuick(30));
    }

    @Test
    public void longTimeframesAreSwing()
    {
        assertFalse(ControlPanel.isQuick(31));
        assertFalse(ControlPanel.isQuick(120));
        assertFalse(ControlPanel.isQuick(480));
        assertFalse(ControlPanel.isQuick(1440));
    }
}
