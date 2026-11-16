package com.flipassistant.ui.livegraphs;

/** Pure: when high alching an item beats flipping it, and the text that says so. */
final class AlchNote {

    private AlchNote() {
    }

    /**
     * Profit of one high alch cast: the alch value, minus the buy price (the instant-sell price plus 1 gp, as the
     * High alch finder buys), minus the nature rune's low price. Null when any input is null.
     */
    static Long profitEach(Integer highAlch, Long low, Long natureLow) {
        if (highAlch == null || low == null || natureLow == null) {
            return null;
        }
        return highAlch - (low + 1) - natureLow;
    }

    /** True when alching makes money and more than the flip (or the flip is unknown). */
    static boolean beatsFlip(Long alchEach, Long flipEach) {
        return alchEach != null && alchEach > 0 && (flipEach == null || alchEach > flipEach);
    }

    /** "ALCH +1,234 ea" */
    static String chipText(long alchEach) {
        return "ALCH +" + LiveFmt.gp(alchEach) + " ea";
    }

    /** "High alch makes +1,234 gp each; flipping makes +567 gp each" (or "has no margin" when unknown). */
    static String tooltip(long alchEach, Long flipEach) {
        String flip = flipEach == null ? "flipping has no margin" : "flipping makes " + signedGp(flipEach) + " gp each";
        return "High alch makes +" + LiveFmt.gp(alchEach) + " gp each; " + flip;
    }

    private static String signedGp(long v) {
        return (v >= 0 ? "+" : "") + LiveFmt.gp(v);
    }
}
