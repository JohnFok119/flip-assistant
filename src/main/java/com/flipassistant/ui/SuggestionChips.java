package com.flipassistant.ui;

import com.flipassistant.engine.Horizon;
import net.runelite.client.ui.FontManager;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.FlowLayout;

/** The horizon chip (QUICK / SWING / LONG) and the confidence chip ("78% sure") under the suggestion card. */
public class SuggestionChips extends JPanel {

    private final JLabel horizonChip = chip();
    private final JLabel confidenceChip = chip();

    public SuggestionChips() {
        super(new FlowLayout(FlowLayout.CENTER, 4, 0));
        setOpaque(false);
        horizonChip.setForeground(Color.BLACK);
        confidenceChip.setForeground(PanelStyle.GREEN);
        confidenceChip.setBackground(PanelStyle.CHIP_BACKGROUND);
        confidenceChip.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PanelStyle.CHIP_BORDER),
                BorderFactory.createEmptyBorder(0, 4, 0, 4)));
        add(horizonChip);
        add(confidenceChip);
        setVisible(false);
    }

    /** Shows the chips for these values, or hides the row when there is no horizon and confidence to show. */
    public void update(Horizon horizon, Double confidence) {
        horizonChip.setVisible(horizon != null);
        if (horizon != null) {
            horizonChip.setText(PanelStyle.horizonLabel(horizon));
            horizonChip.setBackground(PanelStyle.horizonColor(horizon));
        }
        confidenceChip.setVisible(confidence != null);
        if (confidence != null) {
            confidenceChip.setText(PanelStyle.confidenceLabel(confidence));
        }
        setVisible(horizon != null || confidence != null);
    }

    private static JLabel chip() {
        JLabel label = new JLabel();
        label.setOpaque(true);
        label.setFont(FontManager.getRunescapeFont());
        label.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 5));
        return label;
    }
}
