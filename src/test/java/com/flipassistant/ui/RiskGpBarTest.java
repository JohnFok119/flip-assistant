package com.flipassistant.ui;

import com.flipassistant.local.EngineAdapter;
import com.flipassistant.model.RiskLevel;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class RiskGpBarTest {

    /** 8.0M of capital without the bank, 3.2M in the bank (seen): 11.2M with the bank on. */
    private static EngineAdapter.CapitalView view(boolean seen) {
        return new EngineAdapter.CapitalView(8_000_000, seen ? 3_200_000 : 0, seen);
    }

    @Test
    public void formatGpUsesKMAndB() {
        assertEquals("950", RiskGpBar.formatGp(950));
        assertEquals("12.5K", RiskGpBar.formatGp(12_500));
        assertEquals("850K", RiskGpBar.formatGp(850_000));
        assertEquals("1.1M", RiskGpBar.formatGp(1_120_000));
        assertEquals("11.2M", RiskGpBar.formatGp(11_200_000));
        assertEquals("3.0M", RiskGpBar.formatGp(3_024_000));
        assertEquals("1.2B", RiskGpBar.formatGp(1_180_000_000L));
        // just under 1M rolls over instead of showing 1000K
        assertEquals("1.0M", RiskGpBar.formatGp(999_600));
        assertEquals("0", RiskGpBar.formatGp(0));
    }

    @Test
    public void formatPercent() {
        assertEquals("5%", RiskGpBar.formatPercent(0.05));
        assertEquals("35%", RiskGpBar.formatPercent(0.35));
        assertEquals("2.5%", RiskGpBar.formatPercent(0.025));
    }

    @Test
    public void capitalLineShowsTheBankState() {
        assertEquals("Capital 11.2M (bank on)", RiskGpBar.capitalLine(view(true), true));
        assertEquals("Capital 8.0M (bank off)", RiskGpBar.capitalLine(view(true), false));
        // bank on but never opened: nothing from the bank is counted
        assertEquals("Capital 8.0M (bank on)", RiskGpBar.capitalLine(view(false), true));
        assertEquals("Capital — (bank on)", RiskGpBar.capitalLine(null, true));
    }

    @Test
    public void bankHintOnlyWhenOnAndNeverOpened() {
        assertEquals("Open your bank once to count bank coins", RiskGpBar.bankHint(view(false), true));
        assertNull(RiskGpBar.bankHint(view(true), true));
        assertNull(RiskGpBar.bankHint(view(false), false));
        assertNull(RiskGpBar.bankHint(null, true));
    }

    @Test
    public void levelsLineShowsGpAndStopLossPerLevel() {
        // 11.2M: Low 10% = 1.12M, Med 20% = 2.24M, High 35% = 3.92M; custom 27% / 6% = 3.024M
        List<RiskGpBar.Entry> entries = RiskGpBar.entries(RiskLevel.MEDIUM, 27.0, 6.0, false);
        assertEquals("Low 1.1M · −3%   Med 2.2M · −5%   High 3.9M · −8%   "
                + "Custom 3.0M · −6%", RiskGpBar.levelsLine(entries, view(true), true));
    }

    @Test
    public void theBuyRulesCapEveryLevel() {
        // 11.2M counts as 10M, and no level goes over 10% of it; a smaller custom share stays
        List<RiskGpBar.Entry> entries = RiskGpBar.entries(RiskLevel.MEDIUM, 5.0, null, true);
        assertEquals("Low 1.0M · −3%   Med 1.0M · −5%   High 1.0M · −8%   "
                + "Custom 500K · −5%", RiskGpBar.levelsLine(entries, view(true), true));
        // bank off: 10% of 8.0M
        assertTrue(RiskGpBar.levelsLine(entries, view(true), false).contains("High 800K"));
        assertTrue(RiskGpBar.levelsLine(entries, null, true).startsWith("Low — · −3%"));
    }

    @Test
    public void customFallsBackToMediumInTheBar() {
        List<RiskGpBar.Entry> entries = RiskGpBar.entries(RiskLevel.CUSTOM, null, null, false);
        String line = RiskGpBar.levelsLine(entries, view(true), true);
        assertTrue(line, line.endsWith("Custom 2.2M · −5%"));
    }

    @Test
    public void barFollowsTheBankToggle() {
        List<RiskGpBar.Entry> entries = RiskGpBar.entries(RiskLevel.MEDIUM, null, null, false);
        // bank off: 8.0M x 20% = 1.6M
        assertTrue(RiskGpBar.levelsLine(entries, view(true), false).contains("Med 1.6M"));
    }

    @Test
    public void noComputationYetShowsDashes() {
        List<RiskGpBar.Entry> entries = RiskGpBar.entries(RiskLevel.MEDIUM, null, null, false);
        assertTrue(RiskGpBar.levelsLine(entries, null, true).startsWith("Low — · −3%"));
    }

    @Test
    public void onlyTheSelectedLevelIsMarkedSelected() {
        List<RiskGpBar.Entry> entries = RiskGpBar.entries(RiskLevel.HIGH, null, null, false);
        assertEquals(4, entries.size());
        for (RiskGpBar.Entry e : entries) {
            assertEquals(e.label, e.level == RiskLevel.HIGH, e.selected);
        }
        // no level saved: Medium
        assertTrue(RiskGpBar.entries(null, null, null, false).get(1).selected);
    }

    @Test
    public void theBankHintLinesJoinBackIntoTheHint() {
        assertEquals(RiskGpBar.BANK_HINT, String.join(" ", RiskGpBar.BANK_HINT_LINES));
    }

    @Test
    public void rowsWrapBetweenLevelsAtThePanelWidth() {
        // the text widths at 13 px sans-serif: Low 96, Med 98, High 99, Custom 118; the bar has 200 px
        List<List<Integer>> rows = RiskGpBar.pack(new int[]{96, 98, 99, 118}, 4, 200);
        assertEquals("[[0, 1], [2], [3]]", rows.toString());
        // a wider row keeps all four on two lines
        assertEquals("[[0, 1], [2, 3]]", RiskGpBar.pack(new int[]{96, 98, 99, 118}, 4, 230).toString());
        // everything fits one row
        assertEquals("[[0, 1, 2]]", RiskGpBar.pack(new int[]{50, 50, 50}, 4, 200).toString());
        assertEquals("[]", RiskGpBar.pack(new int[]{}, 4, 200).toString());
        // an entry wider than the row still gets a row of its own and never splits
        assertEquals("[[0], [1]]", RiskGpBar.pack(new int[]{300, 50}, 4, 200).toString());
    }
}
