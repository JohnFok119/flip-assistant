package com.flipassistant.log;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.engine.GeTax;
import com.flipassistant.engine.Holding;
import com.flipassistant.local.LocalTradeTracker;
import com.flipassistant.model.SavedOffer;
import com.flipassistant.prices.PriceStore;
import com.flipassistant.ui.UIUtilities;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageBuilder;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

/**
 * Posts one chat line per finished Grand Exchange offer: bought, sold (with profit when a buy price is known)
 * or cancelled. Called by {@link SuggestionLogger} when it records a completed or cancelled offer. The message
 * text is built by pure static functions so it can be tested without a client.
 */
@Singleton
public class ChatReporter {

    static final String PREFIX = "Flip Assistant: ";
    private static final String TIMES = " × ";

    private final Client client;
    private final ClientThread clientThread;
    private final FlipAssistantConfig config;
    private final LocalTradeTracker tradeTracker;
    private final PriceStore priceStore;

    @Inject
    public ChatReporter(Client client, ClientThread clientThread, FlipAssistantConfig config,
                        LocalTradeTracker tradeTracker, PriceStore priceStore) {
        this.client = client;
        this.clientThread = clientThread;
        this.config = config;
        this.tradeTracker = tradeTracker;
        this.priceStore = priceStore;
    }

    /** An offer finished (fully bought or sold). Call before the final fill reaches the trade tracker. */
    public void onCompleted(long accountHash, SavedOffer o, boolean buy) {
        if (!config.enableTradeChatMessages() || o.getQuantitySold() <= 0) {
            return;
        }
        long qty = o.getQuantitySold();
        long avgPrice = o.getSpent() / qty;
        String name = itemName(o.getItemId());
        if (buy) {
            post(boughtMessage(name, qty, avgPrice));
            return;
        }
        Long avgBuy = averageBuyPrice(tradeTracker.holdings(accountHash), o.getItemId());
        Long profit = avgBuy == null ? null : sellProfit(o.getItemId(), qty, avgPrice, avgBuy);
        post(soldMessage(name, qty, avgPrice, profit));
    }

    /** An offer was cancelled, with whatever it had filled. */
    public void onCancelled(SavedOffer o, boolean buy) {
        if (!config.enableTradeChatMessages()) {
            return;
        }
        post(cancelledMessage(buy, itemName(o.getItemId()), o.getQuantitySold(), o.getTotalQuantity()));
    }

    private void post(String text) {
        String message = new ChatMessageBuilder().append(config.chatTextColor(), text).build();
        clientThread.invokeLater(() -> client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", message, ""));
    }

    private String itemName(int itemId) {
        PriceStore.ItemMapping mapping = priceStore.getMapping(itemId);
        return mapping != null && mapping.name != null ? mapping.name : "Item " + itemId;
    }

    // ---------------------------------------------------------------- pure functions

    /** The tracked average buy price of the item, or null when nothing is tracked for it. */
    static Long averageBuyPrice(List<Holding> holdings, int itemId) {
        for (Holding h : holdings) {
            if (h.itemId == itemId && h.quantity > 0) {
                return h.buyPrice;
            }
        }
        return null;
    }

    /** (sell - average buy) x quantity - GE tax x quantity. */
    static long sellProfit(int itemId, long quantity, long avgSellPrice, long avgBuyPrice) {
        return (avgSellPrice - avgBuyPrice) * quantity - GeTax.tax(avgSellPrice, itemId) * quantity;
    }

    static String boughtMessage(String name, long quantity, long avgPrice) {
        return PREFIX + "Bought " + number(quantity) + TIMES + name + " at " + number(avgPrice) + " gp";
    }

    /** profit is null when no buy price is known; the profit part is left out then. */
    static String soldMessage(String name, long quantity, long avgPrice, Long profit) {
        String text = PREFIX + "Sold " + number(quantity) + TIMES + name + " at " + number(avgPrice) + " gp";
        if (profit != null) {
            text += " (" + (profit > 0 ? "+" : "") + UIUtilities.formatProfitWithoutGp(profit) + " profit)";
        }
        return text;
    }

    static String cancelledMessage(boolean buy, String name, long filled, long total) {
        return PREFIX + "Cancelled " + (buy ? "buy" : "sell") + " of " + name
                + " (" + number(filled) + " of " + number(total) + " filled)";
    }

    private static String number(long value) {
        return NumberFormat.getIntegerInstance(Locale.ENGLISH).format(value);
    }
}
