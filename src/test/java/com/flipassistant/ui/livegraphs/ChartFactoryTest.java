package com.flipassistant.ui.livegraphs;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChartFactoryTest {

    @Test
    public void everyModeButSparkHasTheHoverReadout() {
        assertTrue(ChartFactory.hasHover(LiveChart.Mode.TILE));
        assertTrue(ChartFactory.hasHover(LiveChart.Mode.BIG));
        assertFalse(ChartFactory.hasHover(LiveChart.Mode.SPARK));
    }

    @Test
    public void tileAndBigChartsListenToTheMouseButSparkDoesNot() {
        assertEquals(1, ChartFactory.create(LiveChart.Mode.TILE).getMouseMotionListeners().length);
        assertEquals(1, ChartFactory.create(LiveChart.Mode.BIG).getMouseMotionListeners().length);
        assertEquals(0, ChartFactory.create(LiveChart.Mode.SPARK).getMouseMotionListeners().length);
    }
}
