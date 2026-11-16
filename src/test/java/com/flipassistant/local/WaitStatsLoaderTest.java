package com.flipassistant.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.flipassistant.engine.WaitStats;
import com.flipassistant.engine.WaitStats.WaitStat;
import com.google.gson.Gson;
import org.junit.Test;

public class WaitStatsLoaderTest {

    private final Gson gson = new Gson();

    @Test
    public void loadsItems() {
        WaitStats ws = new WaitStatsLoader(gson, "/waitstats/sample.json").load();
        WaitStat s = ws.get(4151);
        assertNotNull(s);
        assertEquals(0.5, s.p1h, 1e-9);
        assertEquals(0.8, s.p8h, 1e-9);
        assertEquals(0.9, s.p24h, 1e-9);
        assertEquals(1.25, s.medianHours, 1e-9);
        assertEquals(3.4, s.medianNetMarginPct, 1e-9);
        assertEquals(600, s.samples);
        assertNull(ws.get(561).medianHours);
        assertNull(ws.get(1));
    }

    @Test
    public void missingResourceIsEmpty() {
        assertNull(new WaitStatsLoader(gson, "/waitstats/nope.json").load().get(4151));
    }

    @Test
    public void malformedIsEmpty() {
        assertEquals(0, new WaitStatsLoader(gson, "/waitstats/bad.json").load().size());
    }

    @Test
    public void bundledFileLoads() {
        WaitStats ws = new WaitStatsLoader(gson).load();
        assertTrue(ws.size() > 0);
        assertNotNull(ws.get(2));
        assertTrue(ws.get(2).samples >= 500);
    }

    @Test
    public void badRowsAreSkippedGoodRowLoads() {
        WaitStats ws = new WaitStatsLoader(gson, "/waitstats/partial.json").load();
        assertNull(ws.get(9));
        assertNull(ws.get(8));
        assertNotNull(ws.get(7));
        assertEquals(600, ws.get(7).samples);
    }
}
