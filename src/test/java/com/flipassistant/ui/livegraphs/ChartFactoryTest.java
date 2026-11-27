package com.flipassistant.ui.livegraphs;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChartFactoryTest {

    @Test
    public void everyModeButSparkHasTheHoverReadout() {
        assertTrue(LiveChart.hasHover(LiveChart.Mode.TILE));
        assertTrue(LiveChart.hasHover(LiveChart.Mode.BIG));
        assertFalse(LiveChart.hasHover(LiveChart.Mode.SPARK));
    }

    @Test
    public void tileAndBigChartsListenToTheMouseButSparkDoesNot() {
        assertEquals(1, new LiveChart(LiveChart.Mode.TILE).getMouseMotionListeners().length);
        assertEquals(1, new LiveChart(LiveChart.Mode.BIG).getMouseMotionListeners().length);
        assertEquals(0, new LiveChart(LiveChart.Mode.SPARK).getMouseMotionListeners().length);
    }
}
