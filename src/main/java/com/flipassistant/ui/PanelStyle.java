package com.flipassistant.ui;

import com.flipassistant.engine.Horizon;

import java.awt.Color;

/** The colours of docs/mockups/panel-layout-A.html (RuneLite's dark theme plus the mockup accents). */
public final class PanelStyle {

    private PanelStyle() {
    }

    public static final Color ORANGE = new Color(0xDC8A00);
    public static final Color BLUE = new Color(0x4FA8FF);
    public static final Color PURPLE = new Color(0xB07CFF);
    public static final Color GREEN = new Color(0x6EDA6E);
    public static final Color RED = new Color(0xFF5A5A);
    public static final Color MUTED = new Color(0x8A8A8A);
    public static final Color TEXT = new Color(0xC6C6C6);
    public static final Color CHIP_BACKGROUND = new Color(0x2F2F2F);
    public static final Color CHIP_BORDER = new Color(0x3D3D3D);
    public static final Color BUTTON_BACKGROUND = new Color(0x333333);
    public static final Color GRID = new Color(0x2C2C2C);

    /** Quick is orange, Swing is blue, Long is purple. */
    public static Color horizonColor(Horizon horizon) {
        if (horizon == Horizon.QUICK) {
            return ORANGE;
        }
        if (horizon == Horizon.SWING) {
            return BLUE;
        }
        return PURPLE; // Horizon.LONG
    }

    /** QUICK, SWING or LONG: the chip text. */
    public static String horizonLabel(Horizon horizon) {
        return horizon == null ? "" : horizon.name();
    }

    /** "78% sure" for a confidence of 0.78. */
    public static String confidenceLabel(double confidence) {
        return Math.round(confidence * 100) + "% sure";
    }

    /** "71%" for a confidence of 0.71 (the short form used on the Next up rows). */
    public static String confidencePercent(double confidence) {
        return Math.round(confidence * 100) + "%";
    }
}
