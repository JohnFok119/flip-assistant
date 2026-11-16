package com.flipassistant.alch;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Invented High alch numbers for the demo screenshots. In this package only because the rows and totals have
 * package-private constructors. Item names and ids are real; every price and count is made up.
 */
public final class DemoAlchData {

    private DemoAlchData() {
    }

    /** The finder's rows, best 4 hour profit first. */
    public static List<AlchFinder.Row> rows() {
        long nature = 151;
        Object[][] items = {
                {1127, "Rune platebody", false, 38400, 36_870L, 125, 410},
                {1163, "Rune full helm", false, 14400, 12_960L, 125, 880},
                {1201, "Rune kiteshield", false, 21120, 19_540L, 125, 520},
                {1333, "Rune scimitar", false, 9600, 8_190L, 125, 1_340},
                {1319, "Rune 2h sword", false, 25600, 24_020L, 125, 360},
                {6585, "Amulet of fury", true, 33_000, 31_120L, 70, 150},
                {11840, "Dragon boots", true, 60_000, 58_090L, 8, 95},
                {1215, "Dragon dagger", true, 21_000, 19_480L, 70, 270},
                {4587, "Dragon scimitar", true, 60_000, 58_410L, 70, 120},
                {1147, "Rune med helm", false, 6_400, 5_020L, 125, 1_020},
        };
        List<AlchFinder.Row> rows = new ArrayList<>();
        for (Object[] it : items) {
            long buy = (Long) it[4];
            int alch = (Integer) it[3];
            long profit = alch - buy - nature;
            int limit = (Integer) it[5];
            rows.add(new AlchFinder.Row((Integer) it[0], (String) it[1], (Boolean) it[2], alch, buy, profit, limit,
                    (long) limit * profit, (Integer) it[6]));
        }
        rows.sort((a, b) -> Long.compare(b.maxPer4h, a.maxPer4h));
        return rows;
    }

    /**
     * Everything the search box can find: the finder's rows plus items the top list leaves out, including ones
     * that lose gp per cast. Invented prices.
     */
    public static List<AlchFinder.Row> searchRows() {
        long nature = 151;
        Object[][] extra = {
                {892, "Rune arrow", false, 96, 41L, null, 12_400},
                {9144, "Runite bolts", true, 99, 4_200L, 11_000, 3_100},
                {1359, "Rune axe", false, 9_600, 11_200L, 125, 640},
                {1432, "Rune mace", false, 6_720, 6_500L, 125, 230},
                {4131, "Rune boots", false, 6_000, 5_800L, 125, 410},
                {560, "Death rune", false, 128, 181L, 11_000, 52_000},
                {1275, "Rune pickaxe", false, 18_000, 17_600L, 70, 310},
        };
        List<AlchFinder.Row> all = new ArrayList<>(rows());
        for (Object[] it : extra) {
            int alch = (Integer) it[3];
            long buy = (Long) it[4];
            long profit = alch - buy - nature;
            Integer limit = (Integer) it[5];
            Long max = limit == null ? null : Long.valueOf(limit * profit);
            all.add(new AlchFinder.Row((Integer) it[0], (String) it[1], (Boolean) it[2], alch, buy, profit, limit,
                    max, (Integer) it[6]));
        }
        // more everyday alch items (fresh) and a few whose price is old (the last number is the price age in seconds)
        Object[][] many = {
                {1347, "Rune warhammer", false, 19_200, 17_900L, 125, 210, 120L},
                {1373, "Rune battleaxe", false, 15_360, 14_200L, 125, 330, 300L},
                {1303, "Rune longsword", false, 12_800, 11_700L, 125, 760, 60L},
                {1289, "Rune sword", false, 10_240, 9_100L, 125, 540, 600L},
                {1185, "Rune sq shield", false, 20_480, 19_100L, 125, 380, 180L},
                {1113, "Rune chainbody", false, 26_880, 25_400L, 125, 290, 90L},
                {1079, "Rune platelegs", false, 25_600, 24_200L, 125, 650, 240L},
                {1093, "Rune plateskirt", false, 25_600, 24_300L, 125, 310, 1_500L},
                {1123, "Adamant platebody", false, 6_400, 5_200L, 125, 1_900, 30L},
                {1161, "Adamant full helm", false, 2_560, 1_900L, 125, 2_400, 45L},
                {1199, "Adamant kiteshield", false, 4_224, 3_300L, 125, 820, 75L},
                {861, "Magic shortbow", false, 1_000, 600L, 125, 1_200, 400L},
                {6920, "Infinity boots", true, 24_000, 22_400L, 70, 140, 800L},
                {6916, "Infinity top", true, 40_000, 38_300L, 70, 90, 210L},
                {10828, "Helm of neitiznot", true, 27_000, 25_100L, 70, 260, 150L},
                {6568, "Obsidian cape", true, 28_800, 26_900L, 70, 340, 330L},
                {6528, "Tzhaar-ket-om", true, 36_000, 34_300L, 70, 120, 500L},
                {2503, "Black d'hide body", true, 7_800, 6_400L, 125, 4_900, 20L},
                {2497, "Black d'hide chaps", true, 5_100, 3_700L, 125, 3_100, 50L},
                {1135, "Green d'hide body", true, 3_120, 1_900L, 125, 6_200, 35L},
                {4720, "Dharok's platebody", true, 20_000, 18_200L, 8, 30, 900L},
                {2615, "Gilded rune plate", true, 38_400, 36_200L, 70, 55, 1_100L},
                {5698, "Dragon dagger (p++)", true, 21_000, 20_600L, 70, 40, 2_400L},
                {3481, "Gilded platebody", true, 19_200, 18_700L, 70, 6, 14_400L},
                {2619, "Gilded rune helm", true, 14_400, 13_900L, 70, 8, 40_000L},
                {4151, "Abyssal whip", true, 72, 1_478_000L, 70, 38, 60L},
                {2577, "Ranger boots", true, 15_000, 14_200L, 70, 70, 7_200L},
        };
        for (Object[] it : many) {
            int alch = (Integer) it[3];
            long buy = (Long) it[4];
            long profit = alch - buy - nature;
            int limit = (Integer) it[5];
            all.add(new AlchFinder.Row((Integer) it[0], (String) it[1], (Boolean) it[2], alch, buy, profit, limit,
                    Long.valueOf(limit * profit), (Integer) it[6], (Long) it[7]));
        }
        all.sort((a, b) -> Long.compare(b.profitPerCast, a.profitPerCast));
        return all;
    }

    /** A session and all-time snapshot of invented casts. */
    public static AlchStats.Snapshot stats() {
        AlchStats.Summary session = new AlchStats.Summary(312, 9_660_000, 468_000, 0, 1_140, 1_477_000,
                Arrays.asList(new AlchStats.ItemLine(1127, 180, 6_912_000, 243_000),
                        new AlchStats.ItemLine(1201, 132, 2_748_000, 225_000)));
        AlchStats.Summary allTime = new AlchStats.Summary(4_860, 148_200_000, 6_730_000, 0, 17_800, 1_361_000,
                Arrays.asList(new AlchStats.ItemLine(1127, 2_900, 111_360_000, 3_850_000)));
        return new AlchStats.Snapshot(session, allTime, true);
    }
}
