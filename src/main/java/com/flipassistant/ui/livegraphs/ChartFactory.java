package com.flipassistant.ui.livegraphs;

/**
 * The one place every Live graphs view builds its chart. All charts share the same drawing, theme colours, coloured
 * buy/sell volume bars and (except the bare SPARK trend line) the hover crosshair with its readout, so a new host
 * only has to ask for a mode here.
 */
final class ChartFactory {

    private ChartFactory() {
    }

    static LiveChart create(LiveChart.Mode mode) {
        return new LiveChart(mode);
    }

    /** True when a chart of this mode shows the hover crosshair and readout. */
    static boolean hasHover(LiveChart.Mode mode) {
        return LiveChart.hasHover(mode);
    }
}
