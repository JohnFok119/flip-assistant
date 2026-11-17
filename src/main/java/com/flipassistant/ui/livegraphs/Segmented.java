package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.PanelStyle;
import com.flipassistant.ui.UiScale;
import net.runelite.client.ui.ColorScheme;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.IntConsumer;

/**
 * A row of real buttons (padding, a border, a minimum height) where one is on, used for the ranges and the columns.
 * Every size multiplies by the window's UI scale; {@link #setScale} works them out again. Swing thread only.
 */
final class Segmented extends JPanel {

    private final Btn[] buttons;
    private final FlowLayout layout;
    private int selected;
    private boolean locked;

    /**
     * @param fontPx    the base font size of the buttons
     * @param minHeight the base minimum height of a button in px
     */
    Segmented(String[] texts, int selected, int fontPx, int minHeight, IntConsumer onSelect) {
        super(new FlowLayout(FlowLayout.LEFT, 4, 0));
        layout = (FlowLayout) getLayout();
        setOpaque(false);
        this.selected = selected;
        buttons = new Btn[texts.length];
        for (int i = 0; i < texts.length; i++) {
            final int index = i;
            Btn b = new Btn(texts[i], fontPx, minHeight);
            b.onClick(() -> {
                if (locked) {
                    return; // the choice is fixed for now; the tooltip says why
                }
                Segmented.this.selected = index;
                paintSelection();
                onSelect.accept(index);
            });
            buttons[i] = b;
            add(b);
        }
        paintSelection();
    }

    /** Highlights one button without telling the listener (the range was changed from elsewhere). */
    void setSelected(int index) {
        selected = index;
        paintSelection();
    }

    /** Locked: clicks do nothing, the buttons get the tooltip and a plain cursor. Null tooltip with false unlocks. */
    void setLocked(boolean locked, String tooltip) {
        this.locked = locked;
        for (Btn b : buttons) {
            b.setToolTipText(locked ? tooltip : null);
            b.setCursor(Cursor.getPredefinedCursor(locked ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
        }
    }

    boolean isLocked() {
        return locked;
    }

    void setScale(double scale) {
        layout.setHgap(UiScale.px(4, scale));
        for (Btn b : buttons) {
            b.setScale(scale);
        }
        revalidate();
    }

    private void paintSelection() {
        for (int i = 0; i < buttons.length; i++) {
            buttons[i].setOn(i == selected);
        }
    }

    /** One button: a label with a border, padding and a minimum height; on = highlighted. */
    static final class Btn extends JLabel {
        private final int fontPx;
        private final int minHeight;
        private double scale = UiScale.DEFAULT;
        private boolean on;

        Btn(String text, int fontPx, int minHeight) {
            super(text, SwingConstants.CENTER);
            this.fontPx = fontPx;
            this.minHeight = minHeight;
            setOpaque(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setScale(UiScale.DEFAULT);
            setOn(false);
        }

        /**
         * Runs the action when the button is pressed and released on it, like a real button. A bare mouseClicked is
         * dropped by AWT when the pointer is over another component at release (a bar that moved under the pointer)
         * or the press and release differ, which made the buttons need a second click.
         */
        void onClick(Runnable action) {
            addMouseListener(new MouseAdapter() {
                private boolean armed;

                @Override
                public void mousePressed(MouseEvent e) {
                    armed = e.getButton() == MouseEvent.BUTTON1;
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    boolean fire = armed && contains(e.getPoint());
                    armed = false;
                    if (fire) {
                        action.run();
                    }
                }
            });
        }

        void setScale(double scale) {
            this.scale = scale;
            setFont(UiScale.font(false, fontPx, scale));
            restyle();
        }

        void setOn(boolean on) {
            this.on = on;
            setForeground(on ? Color.WHITE : PanelStyle.TEXT);
            setBackground(on ? PanelStyle.BUTTON_BACKGROUND : ColorScheme.DARKER_GRAY_COLOR);
            restyle();
        }

        private void restyle() {
            Color edge = on ? ColorScheme.BRAND_ORANGE : PanelStyle.CHIP_BORDER;
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(edge, 1),
                    BorderFactory.createEmptyBorder(UiScale.px(3, scale), UiScale.px(10, scale),
                            UiScale.px(3, scale), UiScale.px(10, scale))));
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(d.width, Math.max(d.height, UiScale.px(minHeight, scale)));
        }
    }
}
