package com.flipassistant.ui;

import com.flipassistant.engine.BuyRules;
import com.flipassistant.local.EngineAdapter;
import com.flipassistant.model.RiskLevel;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;

import java.util.*;

/**
 * The text of the risk gp bar under the risk buttons: line 1 is the capital, line 2 is what each risk level means in
 * gp (the share of total capital one item may take) and its stop-loss. Pure formatting, no Swing components, so it is
 * unit tested; {@link ControlPanel} draws it with plain labels.
 */
public final class RiskGpBar {

    static final String MINUS = "−";
    static final String DOT = "·";
    static final String DASH = "—";
    static final String BANK_HINT = "Open your bank once to count bank coins";
    /** The hint split to fit the side panel width on two lines (joined with a space it is {@link #BANK_HINT}). */
    static final String[] BANK_HINT_LINES = {"Open your bank once", "to count bank coins"};

    private static final RiskLevel[] LEVELS = {RiskLevel.LOW, RiskLevel.MEDIUM, RiskLevel.HIGH, RiskLevel.CUSTOM};

    private RiskGpBar() {
    }

    /** One risk level in the bar. */
    @AllArgsConstructor(access = AccessLevel.PACKAGE)
    static final class Entry {
        final RiskLevel level;
        final String label;
        /** Share of total capital one item may take, 0..1. */
        final double maxShare;
        /** Stop-loss, a fraction below the buy price, 0..1. */
        final double stopLoss;
        final boolean selected;
        /** Guard G8 is on, which caps every level. */
        final boolean buyRules;
    }

    static String labelOf(RiskLevel level) {
        switch (level) {
            case LOW:
                return "Low";
            case HIGH:
                return "High";
            case CUSTOM:
                return "Custom";
            default:
                return "Med";
        }
    }

    /** The four levels with their shares and stop-losses; the custom values (percents, null = Medium's) feed Custom only. */
    static List<Entry> entries(RiskLevel selected, Double customMaxSharePercent, Double customStopLossPercent,
                               boolean buyRules) {
        RiskLevel sel = selected == null ? RiskLevel.MEDIUM : selected;
        List<Entry> out = new ArrayList<>();
        for (RiskLevel level : LEVELS) {
            out.add(new Entry(level, labelOf(level),
                    EngineAdapter.maxShareFor(level, customMaxSharePercent),
                    EngineAdapter.stopLossFor(level, customStopLossPercent),
                    level == sel, buyRules));
        }
        return out;
    }

    /** 11,200,000 gives "11.2M", 850,000 "850K", 12,500 "12.5K", 950 "950", 1.2 billion "1.2B". */
    static String formatGp(long gp) {
        long abs = Math.abs(gp);
        String sign = gp < 0 ? MINUS : "";
        if (abs >= 999_950_000L) {
            return sign + String.format(Locale.ROOT, "%.1fB", abs / 1_000_000_000.0);
        }
        if (abs >= 999_500L) {
            return sign + String.format(Locale.ROOT, "%.1fM", abs / 1_000_000.0);
        }
        if (abs >= 100_000L) {
            return sign + Math.round(abs / 1000.0) + "K";
        }
        if (abs >= 1000L) {
            return sign + String.format(Locale.ROOT, "%.1fK", abs / 1000.0);
        }
        return sign + abs;
    }

    /** 0.05 gives "5%", 0.025 gives "2.5%". */
    static String formatPercent(double fraction) {
        double pct = fraction * 100.0;
        if (Math.abs(pct - Math.rint(pct)) < 1e-9) {
            return String.valueOf((long) Math.rint(pct)) + "%";
        }
        return String.format(Locale.ROOT, "%.1f%%", pct);
    }

    /** "Capital 11.2M (bank on)"; "Capital " + a dash until the first computation. */
    static String capitalLine(EngineAdapter.CapitalView view, boolean bankOn) {
        String capital = view == null ? DASH : formatGp(view.totalCapital(bankOn));
        return "Capital " + capital + (bankOn ? " (bank on)" : " (bank off)");
    }

    /** The note under the capital when the bank counts but was never opened, else null. */
    static String bankHint(EngineAdapter.CapitalView view, boolean bankOn) {
        return bankOn && view != null && !view.bankSeen ? BANK_HINT : null;
    }

    /** "Low 1.1M · −3%": the gp is total capital x the level's share (or G8's cap), the percent is its stop-loss. */
    static String entryText(Entry e, EngineAdapter.CapitalView view, boolean bankOn) {
        long capital = view == null ? 0 : view.totalCapital(bankOn);
        String gp = view == null ? DASH
                : formatGp(Math.round(e.buyRules ? BuyRules.itemCap(capital, e.maxShare) : capital * e.maxShare));
        return e.label + " " + gp + " " + DOT + " " + MINUS + formatPercent(e.stopLoss);
    }

    /** Line 2 as plain text, the entries three spaces apart. */
    static String levelsLine(List<Entry> entries, EngineAdapter.CapitalView view, boolean bankOn) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : entries) {
            if (sb.length() > 0) {
                sb.append("   ");
            }
            sb.append(entryText(e, view, bankOn));
        }
        return sb.toString();
    }

    /**
     * Packs the entries left to right into rows no wider than {@code maxWidth}, {@code gap} apart; an entry never
     * splits. Returns the entry indexes of each row. {@code widths} holds the pixel width of each entry's text.
     */
    static List<List<Integer>> pack(int[] widths, int gap, int maxWidth) {
        List<List<Integer>> rows = new ArrayList<>();
        List<Integer> row = new ArrayList<>();
        int used = 0;
        for (int i = 0; i < widths.length; i++) {
            int needed = row.isEmpty() ? widths[i] : used + gap + widths[i];
            if (!row.isEmpty() && needed > maxWidth) {
                rows.add(row);
                row = new ArrayList<>();
                needed = widths[i];
            }
            row.add(i);
            used = needed;
        }
        if (!row.isEmpty()) {
            rows.add(row);
        }
        return rows;
    }
}
