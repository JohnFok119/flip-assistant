package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.livegraphs.LiveGraphSettings.Column;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/**
 * The Customize panel: a show checkbox and move earlier / later for each column, what the Watching column shows, and
 * the chart options. It edits the {@link LiveGraphSettings} it is given and calls {@code onChange} after each edit.
 * Swing thread only.
 */
final class CustomizePanel extends JPanel {

    private final LiveGraphSettings settings;
    private final Runnable onChange;
    private final Font bold;
    private final Font plain;

    CustomizePanel(LiveGraphSettings settings, Runnable onChange, Font plain, Font bold) {
        this.settings = settings;
        this.onChange = onChange;
        this.plain = plain;
        this.bold = bold;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(LiveGraphsTheme.PANEL);
        setBorder(BorderFactory.createCompoundBorder(LiveGraphsTheme.bevel(), BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        build();
    }

    private void build() {
        removeAll();
        add(heading("Columns"));
        List<Column> order = settings.getOrder();
        for (int i = 0; i < order.size(); i++) {
            Column c = order.get(i);
            JPanel row = new JPanel(new BorderLayout(8, 0));
            row.setOpaque(false);
            JCheckBox show = check(c.label, settings.isShown(c), on -> settings.setShown(c, on));
            row.add(show, BorderLayout.CENTER);
            JPanel moves = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
            moves.setOpaque(false);
            moves.add(arrow("◀", i > 0, () -> move(c, -1)));
            moves.add(arrow("▶", i < order.size() - 1, () -> move(c, 1)));
            row.add(moves, BorderLayout.EAST);
            add(row);
        }
        add(Box.createVerticalStrut(6));
        add(heading("Watching shows"));
        add(check("Current suggestion", settings.isShowSuggestion(), settings::setShowSuggestion));
        add(check("Next up", settings.isShowNextUp(), settings::setShowNextUp));
        add(check("Recently flipped", settings.isShowRecentlyFlipped(), settings::setShowRecentlyFlipped));
        add(Box.createVerticalStrut(6));
        add(heading("Charts"));
        add(check("Volume bars", settings.isVolumeBars(), settings::setVolumeBars));
        add(check("Your offer line", settings.isOfferLine(), settings::setOfferLine));
        add(check("Open the suggestion first", settings.isSuggestionFirst(), settings::setSuggestionFirst));
        revalidate();
        repaint();
    }

    private void move(Column c, int delta) {
        settings.move(c, delta);
        onChange.run();
        build();
    }

    private JLabel heading(String text) {
        JLabel l = new JLabel(text);
        l.setFont(bold);
        l.setForeground(LiveGraphsTheme.TITLE);
        l.setAlignmentX(LEFT_ALIGNMENT);
        l.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        return l;
    }

    private JCheckBox check(String text, boolean on, java.util.function.Consumer<Boolean> set) {
        JCheckBox box = new JCheckBox(text, on);
        box.setFont(plain);
        box.setOpaque(false);
        box.setForeground(LiveGraphsTheme.FG);
        box.setFocusPainted(false);
        box.setAlignmentX(LEFT_ALIGNMENT);
        box.addActionListener(e -> {
            set.accept(box.isSelected());
            onChange.run();
        });
        return box;
    }

    private JComponent arrow(String glyph, boolean enabled, Runnable action) {
        JLabel l = new JLabel(glyph);
        l.setFont(plain);
        l.setForeground(enabled ? LiveGraphsTheme.FG : LiveGraphsTheme.BEVEL_LIGHT);
        if (enabled) {
            l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            l.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    action.run();
                }
            });
        }
        return l;
    }
}
