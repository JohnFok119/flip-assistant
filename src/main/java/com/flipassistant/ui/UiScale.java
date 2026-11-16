package com.flipassistant.ui;

import net.runelite.client.ui.FontManager;

import java.awt.Font;
import java.util.Locale;

/**
 * The UI scale of the Live graphs window (Ctrl+wheel zooms the whole window) and the helpers that turn a base size
 * into a scaled one. No global Swing setting is touched: every font and every dimension in the window and its charts
 * is multiplied by the scale factor and worked out again when the factor changes.
 */
public final class UiScale {

    private UiScale() {
    }

    public static final double MIN = 0.75;
    public static final double MAX = 2.0;
    public static final double STEP = 0.1;
    public static final double DEFAULT = 1.0;
    /** At this size or smaller the small OSRS font is used. */
    static final int SMALL_FONT_MAX_PX = 12;

    /**
     * The nearest allowed scale: 0.75 up to 2.0 in steps of 0.1 (the floor 0.75 sits between 0.7 and 0.8). Anything
     * that is not a number gives the default.
     */
    public static double clamp(double scale) {
        if (Double.isNaN(scale) || Double.isInfinite(scale)) {
            return DEFAULT;
        }
        if (scale <= MIN) {
            return MIN;
        }
        double snapped = Math.round(scale * 10) / 10.0;
        return Math.max(MIN, Math.min(MAX, snapped));
    }

    /** The scale after some wheel steps: positive zooms in, negative zooms out; one step is 0.1. */
    public static double step(double current, int steps) {
        double base = current <= MIN ? 0.7 : current;
        return clamp(base + steps * STEP);
    }

    /** A size in px multiplied by the scale, rounded, never under 1. */
    public static int size(int base, double scale) {
        return Math.max(1, (int) Math.round(base * scale));
    }

    /** The same helper under the name that reads right for a distance. */
    public static int px(int base, double scale) {
        return size(base, scale);
    }

    /** 120 for a scale of 1.2. */
    public static int percent(double scale) {
        return (int) Math.round(scale * 100);
    }

    /** The text shown in the top bar while zooming: "Zoom 120%". */
    public static String label(double scale) {
        return String.format(Locale.US, "Zoom %d%%", percent(scale));
    }

    /**
     * The OSRS font (the one RuneLite uses) for text of {@code basePx} at a scale. Every window and chart font comes
     * from here. The small OSRS font is used only where the scaled size is 12 px or less.
     */
    public static Font font(boolean bold, int basePx, double scale) {
        int px = size(basePx, scale);
        if (px <= SMALL_FONT_MAX_PX) {
            return FontManager.getRunescapeSmallFont();
        }
        return (bold ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeFont()).deriveFont((float) px);
    }
}
