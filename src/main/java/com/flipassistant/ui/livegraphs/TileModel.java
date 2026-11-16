package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;

import java.awt.Image;
import java.util.Collections;
import java.util.List;

/** Everything the Cards view shows for one item, worked out by the window. Plain data. */
final class TileModel {
    int itemId;
    String name = "";
    Image icon;
    LiveGraphsTheme.Status status;
    String statusLine = "";
    /** True when the player pinned the item (it may also sit in another group). */
    boolean pinned;
    List<Candles.Point> points = Collections.emptyList();
    Range range = Range.HOURS_6;
    /** "BUY" or "SELL" when the player has an offer; null for none. */
    String offerSide;
    long offerRemaining;
    long offerPrice;
    long offerFilled;
    long offerQuantity;
    /** The suggested price as a dashed line; 0 for none. */
    long suggestedPrice;
    Long high;
    Long low;
    Long limit;
    /** Profit of one high alch cast when it beats the flip; null for no note. */
    Long alchEach;
    QuotePanel.OfferInfo offerInfo;
    /** True while the item's price series is still being fetched. */
    boolean loading;
}
