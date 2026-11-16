package com.flipassistant.controller;

import com.flipassistant.engine.Holding;
import com.flipassistant.local.FlipBadges;
import com.flipassistant.local.LocalTradeTracker;
import com.flipassistant.model.InventorySlotTooltipData;
import com.flipassistant.model.TooltipHoverSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.client.game.ItemManager;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.util.Collections;

/** Tooltip data for a hovered inventory or bank item, from the local holdings of the current account. */
@Singleton
@Slf4j
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class InventorySlotTooltipDataProvider {

    private final ItemManager itemManager;
    private final ItemController itemController;
    private final LocalTradeTracker localTradeTracker;
    private final Client client;

    /** @return the tooltip for a item being flipped, or null when the player holds none from a GE buy */
    public InventorySlotTooltipData getTooltipData(int itemId, int quantity, TooltipHoverSource source) {
        int unnotedItemId = itemController.toUnnotedItemId(itemId);
        Holding holding = FlipBadges.byItemId(localTradeTracker.suggestedHoldings(client.getAccountHash())).get(unnotedItemId);
        if (holding == null) {
            return null;
        }
        String itemName = itemManager.getItemComposition(unnotedItemId).getName();
        return new InventorySlotTooltipData(unnotedItemId, quantity, itemName,
                Collections.singletonList(FlipBadges.tooltipLine(holding)));
    }
}
