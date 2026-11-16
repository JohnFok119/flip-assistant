package com.flipassistant.ui.livegraphs;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class LiveFmtTest {

    @Test
    public void gpUsesThousandsSeparators() {
        assertEquals("1,234,567", LiveFmt.gp(1_234_567));
        assertEquals("144", LiveFmt.gp(144));
    }

    @Test
    public void gpShortForms() {
        assertEquals("950", LiveFmt.gpShort(950));
        assertEquals("9.3K", LiveFmt.gpShort(9_300));
        assertEquals("93K", LiveFmt.gpShort(93_000));
        assertEquals("142K", LiveFmt.gpShort(142_000));
        assertEquals("1.42M", LiveFmt.gpShort(1_420_000));
        assertEquals("2.1B", LiveFmt.gpShort(2_100_000_000L));
        assertEquals("-45K", LiveFmt.gpShort(-45_000));
        assertEquals("1M", LiveFmt.gpShort(999_700));
        assertEquals("10M", LiveFmt.gpShort(10_000_000));
    }

    @Test
    public void changePercent() {
        assertEquals(10.0, LiveFmt.changePct(100, 110), 1e-9);
        assertNull(LiveFmt.changePct(0, 5));
        assertEquals("+10.0%", LiveFmt.pct(10.0));
        assertEquals("-0.4%", LiveFmt.pct(-0.44));
        assertEquals("0.0%", LiveFmt.pct(0.01));
        assertEquals("-", LiveFmt.pct(null));
    }

    @Test
    public void pillHasArrow() {
        assertEquals("▲ 1.2%", LiveFmt.pillText(1.24));
        assertEquals("▼ 0.4%", LiveFmt.pillText(-0.44));
        assertEquals("-", LiveFmt.pillText(null));
    }

    @Test
    public void fillTextAndPct() {
        assertEquals("1,054 / 4,160", LiveFmt.fillText(1054, 4160));
        assertEquals(25, LiveFmt.fillPct(1054, 4160));
        assertEquals(0, LiveFmt.fillPct(5, 0));
        assertEquals(100, LiveFmt.fillPct(9, 4));
    }

    @Test
    public void hoverAndOhlcStrips() {
        assertEquals("01-01 00:00 UTC  High 144  Low -  Vol 1,200", LiveFmt.hoverText(1_767_225_600L, 144L, null, 1200));
        assertEquals("O 140  H 150  L 138  C 144  Vol 1h 9.3K", LiveFmt.ohlcText(140, 150, 138, 144, 9300));
    }

    @Test
    public void updatedAgoBranches() {
        assertEquals("Updating…", LiveFmt.updatedAgo(1_000_000, 0));
        assertEquals("Updated 0s ago", LiveFmt.updatedAgo(1_000_000, 1_000_000));
        assertEquals("Updated 0s ago", LiveFmt.updatedAgo(1_000_000, 1_005_000));
        assertEquals("Updated 59s ago", LiveFmt.updatedAgo(1_059_000, 1_000_000));
        assertEquals("Updated 1m ago", LiveFmt.updatedAgo(1_060_000, 1_000_000));
        assertEquals("Updated 59m ago", LiveFmt.updatedAgo(1_000_000 + 3_599_000, 1_000_000));
        assertEquals("Updated 1h ago", LiveFmt.updatedAgo(1_000_000 + 3_600_000, 1_000_000));
    }

    @Test
    public void staleBoundary() {
        assertEquals(false, LiveFmt.isStale(1_000_000, 0));
        assertEquals(false, LiveFmt.isStale(1_179_999, 1_000_000));
        assertEquals(true, LiveFmt.isStale(1_180_000, 1_000_000));
    }
}
