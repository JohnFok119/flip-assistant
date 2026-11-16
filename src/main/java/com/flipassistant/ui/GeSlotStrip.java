package com.flipassistant.ui;

import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.StatusOfferList;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.AsyncBufferedImage;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GridLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Locale;
import java.util.function.IntFunction;

/**
 * A row of the player's 8 Grand Exchange slots above the Flips-tab graph: a "Suggestion" button on the left and
 * two rows of four tiles. A tile shows the item icon, a thin progress bar and a coloured edge (green buying,
 * orange selling, grey empty, a check mark when complete). Clicking a tile pins the graph to that slot's item;
 * "Suggestion" (or a pinned slot turning empty) goes back to following the suggestion.
 *
 * <p>Swing thread only. Offers arrive through {@link #onOffer}.
 */
public class GeSlotStrip extends JPanel {

    /** What a tile shows. A cancelled offer keeps its side's kind (BUYING or SELLING) with a stalled bar. */
    public enum Kind { EMPTY, BUYING, SELLING, COMPLETE }

    static final int BUTTON_WIDTH = 82;
    static final int TILE_W = (MainPanel.CONTENT_WIDTH - BUTTON_WIDTH - 2) / 4;
    static final int TILE_H = 30;

    private static final Color EDGE_EMPTY = new Color(0x4A4A4A);
    private static final Color TILE_BG = new Color(0x2A2A2A);

    private final Tile[] tiles = new Tile[StatusOfferList.NUM_SLOTS];
    private final JButton suggestionButton = new JButton("Suggestion");
    private final IntFunction<Image> iconSource;
    private int pinnedSlot = -1;
    private Runnable selectionListener = () -> { };

    /** @param iconSource item id to icon (for example ItemManager::getImage); may be null or return null */
    public GeSlotStrip(IntFunction<Image> iconSource) {
        this.iconSource = iconSource;
        setLayout(new BorderLayout(2, 0));
        setOpaque(false);

        suggestionButton.setFocusable(false);
        suggestionButton.setMargin(new java.awt.Insets(0, 0, 0, 0));
        suggestionButton.setFont(FontManager.getRunescapeFont());
        suggestionButton.setPreferredSize(new Dimension(BUTTON_WIDTH, TILE_H * 2 + 2));
        suggestionButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        suggestionButton.setToolTipText("Graph follows the current suggestion");
        suggestionButton.addActionListener(e -> followSuggestion());
        add(suggestionButton, BorderLayout.WEST);

        JPanel grid = new JPanel(new GridLayout(2, 4, 2, 2));
        grid.setOpaque(false);
        for (int i = 0; i < tiles.length; i++) {
            tiles[i] = new Tile(i);
            grid.add(tiles[i]);
        }
        add(grid, BorderLayout.CENTER);
        setPreferredSize(new Dimension(MainPanel.CONTENT_WIDTH, TILE_H * 2 + 2));
        setMaximumSize(new Dimension(MainPanel.CONTENT_WIDTH, TILE_H * 2 + 2));
        refresh();
    }

    // ---------------------------------------------------------------- pure logic

    /** The tile state of an offer. */
    public static Kind kindOf(Offer o) {
        if (o == null || o.getStatus() == null || o.getStatus() == OfferStatus.EMPTY) {
            return Kind.EMPTY;
        }
        if (!o.isActive() && o.getAmountTotal() > 0 && o.getAmountTraded() >= o.getAmountTotal()) {
            return Kind.COMPLETE;
        }
        return o.getStatus() == OfferStatus.SELL ? Kind.SELLING : Kind.BUYING;
    }

    /** Filled share of the offer, 0 to 1. */
    public static double progressOf(Offer o) {
        if (o == null || o.getAmountTotal() <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(1, (double) o.getAmountTraded() / o.getAmountTotal()));
    }

    /** "Slot 3: Buy 1,594 x Plank at 113 - 598/1,594 filled"; an empty slot reads "Slot 3: empty". */
    public static String tooltipOf(int slot, Offer o, String itemName) {
        String head = "Slot " + (slot + 1) + ": ";
        if (kindOf(o) == Kind.EMPTY) {
            return head + "empty";
        }
        String side = o.getStatus() == OfferStatus.SELL ? "Sell" : "Buy";
        String name = itemName == null || itemName.isEmpty() ? "item " + o.getItemId() : itemName;
        return head + side + " " + num(o.getAmountTotal()) + " × " + name + " at " + num(o.getPrice())
                + " — " + num(o.getAmountTraded()) + "/" + num(o.getAmountTotal()) + " filled";
    }

    private static String num(long n) {
        return String.format(Locale.US, "%,d", n);
    }

    static Color edgeColor(Offer o) {
        Kind kind = kindOf(o);
        if (kind == Kind.EMPTY) {
            return EDGE_EMPTY;
        }
        return o.getStatus() == OfferStatus.SELL ? PanelStyle.ORANGE : PanelStyle.GREEN;
    }

    // ---------------------------------------------------------------- state

    /** Sets the offer of one slot (0 to 7) and its item name (null when unknown). Swing thread. */
    public void onOffer(int slot, Offer offer, String itemName) {
        if (slot < 0 || slot >= tiles.length) {
            return;
        }
        tiles[slot].set(offer, itemName);
        if (slot == pinnedSlot && kindOf(offer) == Kind.EMPTY) {
            pinnedSlot = -1; // the pinned slot emptied: back to the suggestion
        }
        refresh();
        selectionListener.run();
    }

    /** Pins the graph to a slot's item. An empty slot cannot be pinned. */
    public void pin(int slot) {
        if (slot < 0 || slot >= tiles.length || kindOf(tiles[slot].offer) == Kind.EMPTY) {
            return;
        }
        pinnedSlot = slot;
        refresh();
        selectionListener.run();
    }

    /** Unpins: the graph follows the suggestion again. */
    public void followSuggestion() {
        pinnedSlot = -1;
        refresh();
        selectionListener.run();
    }

    public boolean isFollowingSuggestion() {
        return pinnedSlot < 0;
    }

    /** The pinned slot's offer, or null while following the suggestion. */
    public Offer getPinnedOffer() {
        return pinnedSlot < 0 ? null : tiles[pinnedSlot].offer;
    }

    public String getPinnedName() {
        return pinnedSlot < 0 ? null : tiles[pinnedSlot].name;
    }

    /** Called (Swing thread) after any offer change or pin change. */
    public void setSelectionListener(Runnable listener) {
        this.selectionListener = listener == null ? () -> { } : listener;
    }

    private void refresh() {
        boolean following = pinnedSlot < 0;
        suggestionButton.setBackground(following ? ColorScheme.BRAND_ORANGE : PanelStyle.BUTTON_BACKGROUND);
        suggestionButton.setForeground(following ? Color.BLACK : PanelStyle.TEXT);
        for (Tile t : tiles) {
            t.refresh(t.slot == pinnedSlot);
        }
    }

    // ---------------------------------------------------------------- tile

    private final class Tile extends JComponent {
        final int slot;
        Offer offer = Offer.getEmptyOffer(0);
        String name;
        private boolean selected;
        private Image icon;
        private int iconItemId = -1;

        Tile(int slot) {
            this.slot = slot;
            setPreferredSize(new Dimension(TILE_W, TILE_H));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    pin(Tile.this.slot);
                }
            });
        }

        void set(Offer o, String itemName) {
            offer = o == null ? Offer.getEmptyOffer(slot) : o;
            name = itemName;
            int wanted = kindOf(offer) == Kind.EMPTY ? -1 : offer.getItemId();
            if (wanted != iconItemId) {
                iconItemId = wanted;
                icon = null;
                if (wanted > 0 && iconSource != null) {
                    icon = iconSource.apply(wanted);
                    if (icon instanceof AsyncBufferedImage) {
                        ((AsyncBufferedImage) icon).onLoaded(this::repaint);
                    }
                }
            }
        }

        void refresh(boolean isSelected) {
            selected = isSelected;
            boolean empty = kindOf(offer) == Kind.EMPTY;
            setCursor(Cursor.getPredefinedCursor(empty ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
            setToolTipText(tooltipOf(slot, offer, name));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                Kind kind = kindOf(offer);
                g2.setColor(TILE_BG);
                g2.fillRect(0, 0, w, h);

                if (kind == Kind.EMPTY) {
                    g2.setColor(new Color(0, 0, 0, 90));
                    g2.fillRect(0, 0, w, h);
                    g2.setColor(PanelStyle.MUTED);
                    g2.setFont(FontManager.getRunescapeFont());
                    FontMetrics fm = g2.getFontMetrics();
                    String s = String.valueOf(slot + 1);
                    g2.drawString(s, (w - fm.stringWidth(s)) / 2, 2 + (21 + fm.getAscent()) / 2 - 1);
                } else if (icon != null) {
                    int iw = icon.getWidth(null) > 0 ? Math.min(24, icon.getWidth(null)) : 24;
                    int ih = icon.getHeight(null) > 0 ? Math.min(21, icon.getHeight(null)) : 21;
                    g2.drawImage(icon, (w - iw) / 2, 2, iw, ih, null);
                }

                // progress bar along the bottom
                Color edge = edgeColor(offer);
                int barY = h - 6;
                g2.setColor(new Color(0x181818));
                g2.fillRect(3, barY, w - 6, 3);
                if (kind != Kind.EMPTY) {
                    g2.setColor(edge);
                    g2.fillRect(3, barY, (int) Math.round((w - 6) * progressOf(offer)), 3);
                }

                if (kind == Kind.COMPLETE) {
                    g2.setColor(Color.WHITE);
                    g2.setStroke(new BasicStroke(1.8f));
                    int cx = w - 11;
                    g2.drawLine(cx, 8, cx + 2, 11);
                    g2.drawLine(cx + 2, 11, cx + 6, 4);
                }

                // the coloured edge; a selected tile gets a white outer edge inside the coloured one
                g2.setStroke(new BasicStroke(1.5f));
                g2.setColor(edge);
                g2.drawRect(0, 0, w - 1, h - 1);
                if (selected) {
                    g2.setStroke(new BasicStroke(1.5f));
                    g2.setColor(Color.WHITE);
                    g2.drawRect(2, 2, w - 5, h - 5);
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
