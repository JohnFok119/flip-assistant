package com.flipassistant.util;

import com.flipassistant.local.LocalTradeTracker;
import com.flipassistant.model.*;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.util.Arrays;
import java.util.HashSet;

@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class ProfitCalculator {
    private final static long MAX_PRICE_FOR_GE_TAX = 250000000;
    private final static long GE_TAX_CAP = 5000000;
    private final static double GE_TAX = 0.02;
    private final static int GE_SLOT_COUNT = 8;
    private final static HashSet<Integer> GE_TAX_EXEMPT_ITEMS = new HashSet<>(
            Arrays.asList(8011, 365, 2309, 882, 806, 1891, 8010, 1755, 28824, 2140, 2142, 8009, 5325, 1785, 2347, 347,
                    884, 807, 28790, 379, 8008, 355, 2327, 558, 1733, 13190, 233, 351, 5341, 2552, 329, 8794, 5329,
                    5343, 1735, 315, 952, 886, 808, 8013, 361, 8007, 5331));

    private final Client client;
    private final OfferManager offerManager;
    private final LocalTradeTracker localTradeTracker;

    public static long getPostTaxPrice(int itemId, long price) {
        return price - getTaxAmount(itemId, price);
    }

    public static long getTaxAmount(int itemId, long price) {
        if (GE_TAX_EXEMPT_ITEMS.contains(itemId)) {
            return 0;
        }

        if (price >= MAX_PRICE_FOR_GE_TAX) {
            return GE_TAX_CAP;
        }

        return (long) Math.floor(price * GE_TAX);
    }

    public static long calculateProfitPerItem(int itemId, long sellPrice, long avgBuyPrice) {
        return getPostTaxPrice(itemId, sellPrice) - avgBuyPrice;
    }

    public Long calculateSlotProfit(int slotIndex) {
        long accountHash = client.getAccountHash();
        SavedOffer offer = offerManager.loadOffer(accountHash, slotIndex);
        if (offer == null || !offer.getOfferStatus().equals(OfferStatus.SELL)) {
            return null;
        }
        Long avgBuyPrice = averageBuyPrice(offer.getItemId());
        if (avgBuyPrice == null) {
            return null;
        }
        return calculateProfitPerItem(offer.getItemId(), offer.getPrice(), avgBuyPrice) * offer.getTotalQuantity();
    }

    public Double calculateSuggestionRoi(Suggestion suggestion, double suggestionProfit) {
        Long costBasis = calculateSuggestionCostBasis(suggestion);
        if (costBasis == null || costBasis <= 0) {
            return null;
        }
        return suggestionProfit / (double) costBasis;
    }

    public Long calculateSuggestionCostBasis(Suggestion suggestion) {
        if (suggestion == null || suggestion.getPrice() <= 0 || suggestion.getQuantity() <= 0) {
            return null;
        }
        if (suggestion.isBuySuggestion()) {
            return (long) suggestion.getPrice() * suggestion.getQuantity();
        }
        if (suggestion.isSellSuggestion()) {
            Long avgBuyPrice = averageBuyPrice(suggestion.getItemId());
            if (avgBuyPrice == null) {
                return null;
            }
            return avgBuyPrice * suggestion.getQuantity();
        }
        return null;
    }

    public Long calculateProfitPerItem(int itemId, long sellPrice) {
        if (sellPrice <= 0) {
            return null;
        }
        Long avgBuyPrice = averageBuyPrice(itemId);
        if (avgBuyPrice == null) {
            return null;
        }
        return calculateProfitPerItem(itemId, sellPrice, avgBuyPrice);
    }

    /**
     * Profit of the saved sell offer whose item has this name. With several sell offers of the same item, the one
     * whose total quantity matches wins; without such a match the first one is used. Null when none matches or the
     * buy price is unknown. Client thread only.
     */
    public Long getProfitByItemName(String itemName, int totalQuantity) {
        if (itemName == null) {
            return null;
        }
        long accountHash = client.getAccountHash();
        SavedOffer match = null;
        for (int slotIndex = 0; slotIndex < GE_SLOT_COUNT; slotIndex++) {
            SavedOffer offer = offerManager.loadOffer(accountHash, slotIndex);
            if (offer == null || !offer.getOfferStatus().equals(OfferStatus.SELL)) {
                continue;
            }
            ItemComposition composition = client.getItemDefinition(offer.getItemId());
            if (composition == null || !itemName.equals(composition.getName())) {
                continue;
            }
            if (offer.getTotalQuantity() == totalQuantity) {
                match = offer;
                break;
            }
            if (match == null) {
                match = offer;
            }
        }
        if (match == null) {
            return null;
        }
        Long buyPrice = averageBuyPrice(match.getItemId());
        if (buyPrice == null) {
            return null;
        }
        return calculateProfitPerItem(match.getItemId(), match.getPrice(), buyPrice) * match.getTotalQuantity();
    }

    private Long averageBuyPrice(int itemId) {
        Long price = localTradeTracker.averageBuyPrice(client.getAccountHash(), itemId);
        return price != null && price > 0 ? price : null;
    }
}
