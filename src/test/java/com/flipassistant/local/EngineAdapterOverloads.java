package com.flipassistant.local;

import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Candidate;
import com.flipassistant.engine.GeTax;
import com.flipassistant.engine.GuardModes;
import com.flipassistant.engine.Holding;
import com.flipassistant.engine.Horizon;
import com.flipassistant.engine.ItemEvaluator;
import com.flipassistant.engine.ItemHistory;
import com.flipassistant.engine.ItemMarket;
import com.flipassistant.engine.Market;
import com.flipassistant.engine.ReasonCode;
import com.flipassistant.engine.Settings;
import com.flipassistant.engine.SettingsOf;
import com.flipassistant.engine.SkipKey;
import com.flipassistant.engine.SkipList;
import com.flipassistant.engine.Slot;
import com.flipassistant.engine.SuggestionEngine;
import com.flipassistant.engine.WaitStats;
import com.flipassistant.model.AccountStatus;
import com.flipassistant.model.GrandExchangeUncollectedManager;
import com.flipassistant.model.ItemPrice;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferManager;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.RiskLevel;
import com.flipassistant.model.SavedOffer;
import com.flipassistant.model.StatusOfferList;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionPreferencesManager;
import com.flipassistant.model.SuggestionType;
import com.flipassistant.prices.PriceStore;
import com.flipassistant.prices.WikiPriceClient;
import com.flipassistant.ui.graph.model.Data;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Short overloads of the EngineAdapter builders, kept for the tests; main code calls the full forms. */
final class EngineAdapterOverloads {

    private EngineAdapterOverloads() {}

    /**
     * Engine account state.
     * Cash = inventory gp + uncollected coins. Slots come from the GE offers, the saved placed-time and fill estimate,
     * and the uncollected flags. Holdings are the tracked ones minus the units already in sell offers (the unsold rest
     * of active and cancelled sells) and in running buys.
     * totalSlots is 8 for members and 3 for free-to-play.
     */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec) {
        return buildAccount(market, inventoryGp, uncollectedItems, offers, savedOffers, slotsWithUncollected,
                trackedHoldings, buyLimitUsage, reservedSlots, members, nowSec, Collections.<Integer, Long>emptyMap());
    }

    /** Same, with the average buy price per item, which sell offers carry so a re-price can keep break-even. */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec,
                                Map<Integer, Long> avgBuyByItem) {
        return buildAccount(market, inventoryGp, uncollectedItems, offers, savedOffers, slotsWithUncollected,
                trackedHoldings, buyLimitUsage, reservedSlots, members, nowSec, avgBuyByItem,
                Collections.<Integer, Long>emptyMap());
    }

    /**
     * Same, and the units waiting inside each slot (slot index to units of that slot's item). Units still inside a
     * running (active) BUY offer are not held: they cannot be sold or collected until the offer is over. A running
     * buy whose waiting units are unknown but whose slot is flagged uncollected counts every filled unit as inside.
     */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec,
                                Map<Integer, Long> avgBuyByItem,
                                Map<Integer, Long> uncollectedUnitsBySlot) {
        return buildAccount(market, inventoryGp, uncollectedItems, offers, savedOffers, slotsWithUncollected,
                trackedHoldings, buyLimitUsage, reservedSlots, members, nowSec, avgBuyByItem, uncollectedUnitsBySlot,
                null);
    }

    /**
     * Same, and the units of each item the player can actually have on them: inventory plus bank, per item id (see
     * {@link #carriedUnits}). When given, what the engine may sell of an item never exceeds those units plus the units
     * in the GE slots. The tracked holdings themselves are never reduced. Null = no cap (the bank was never seen).
     */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec,
                                Map<Integer, Long> avgBuyByItem,
                                Map<Integer, Long> uncollectedUnitsBySlot,
                                Map<Integer, Long> carriedUnits) {
        return buildAccount(market, inventoryGp, uncollectedItems, offers, savedOffers, slotsWithUncollected,
                trackedHoldings, buyLimitUsage, reservedSlots, members, nowSec, avgBuyByItem, uncollectedUnitsBySlot,
                carriedUnits, 0L);
    }

    /**
     * Same, and the bank coins to count as capital (0 when the toggle is off or the bank was never seen). The cash
     * to spend is the carried gp + uncollected coins + bank coins. The total capital is that cash + the gp locked in
     * the unfilled part of active buys + every tracked holding at its average buy price (units sitting in sell
     * offers and in running buys included: they are still the player's money).
     */
    static Account buildAccount(Market market,
                                long inventoryGp,
                                Map<Integer, Long> uncollectedItems,
                                StatusOfferList offers,
                                List<SavedOffer> savedOffers,
                                Set<Integer> slotsWithUncollected,
                                List<Holding> trackedHoldings,
                                Map<Integer, BuyLimitUsage> buyLimitUsage,
                                int reservedSlots,
                                boolean members,
                                long nowSec,
                                Map<Integer, Long> avgBuyByItem,
                                Map<Integer, Long> uncollectedUnitsBySlot,
                                Map<Integer, Long> carriedUnits,
                                long bankCoins) {
        return EngineAdapter.buildAccount(market, inventoryGp, uncollectedItems, offers, savedOffers, slotsWithUncollected,
                trackedHoldings, buyLimitUsage, reservedSlots, members, nowSec, avgBuyByItem, uncollectedUnitsBySlot,
                carriedUnits, bankCoins, true);
    }

    /** minProfit null (no setting) means no minimum, 0 gp. */
    static Settings buildSettings(int timeframeMinutes, RiskLevel risk, Long minProfit, boolean f2pOnly,
                                  boolean sellOnly, Collection<Integer> blockedItemIds) {
        return SettingsOf.of(EngineAdapter.toEngineRisk(risk), EngineAdapter.horizonFor(timeframeMinutes), minProfit == null ? 0L : minProfit,
                f2pOnly, sellOnly, new java.util.HashSet<>(blockedItemIds));
    }

    /**
     * Same as above plus the optional thresholds (percents are divided by 100) and the items currently skipped.
     * The thresholds are the player's Custom values: they apply only under the Custom risk level, where an empty
     * one (null) uses Medium's value. Under Low, Medium and High they are ignored and the level's own apply.
     */
    static Settings buildSettings(int timeframeMinutes, RiskLevel risk, Long minProfit, boolean f2pOnly,
                                  boolean sellOnly, Collection<Integer> blockedItemIds, Double maxSharePercent,
                                  Double stopLossPercent, Long minHourlyVolume, Set<Integer> skippedItemIds) {
        return buildSettings(timeframeMinutes, risk, minProfit, f2pOnly, sellOnly, blockedItemIds, maxSharePercent,
                stopLossPercent, minHourlyVolume, skippedItemIds, Collections.<SkipKey>emptySet());
    }

    /** Same, and every skip held (any suggestion type, see {@link SkipKey}). */
    static Settings buildSettings(int timeframeMinutes, RiskLevel risk, Long minProfit, boolean f2pOnly,
                                  boolean sellOnly, Collection<Integer> blockedItemIds, Double maxSharePercent,
                                  Double stopLossPercent, Long minHourlyVolume, Set<Integer> skippedItemIds,
                                  Set<SkipKey> skippedKeys) {
        return buildSettings(timeframeMinutes, risk, minProfit, 0.0, f2pOnly, sellOnly, blockedItemIds,
                maxSharePercent, stopLossPercent, minHourlyVolume, skippedItemIds, skippedKeys);
    }

    /** Same, and the minimum margin percent after tax (0 or less = off). */
    static Settings buildSettings(int timeframeMinutes, RiskLevel risk, Long minProfit, double minMarginPercent,
                                  boolean f2pOnly, boolean sellOnly, Collection<Integer> blockedItemIds,
                                  Double maxSharePercent, Double stopLossPercent, Long minHourlyVolume,
                                  Set<Integer> skippedItemIds, Set<SkipKey> skippedKeys) {
        return EngineAdapter.buildSettings(timeframeMinutes, risk, minProfit, minMarginPercent, f2pOnly, sellOnly, blockedItemIds,
                maxSharePercent, stopLossPercent, minHourlyVolume, skippedItemIds, skippedKeys,
                GuardModes.defaults(), Collections.<Integer>emptySet(), false);
    }

    /** Engine suggestion to the UI's suggestion. See the mapping notes in the method for each type. */
    static Suggestion toModelSuggestion(com.flipassistant.engine.Suggestion s, List<Slot> slots, PriceStore store,
                                        int id, long nowSec) {
        return toModelSuggestion(s, slots, store, id, nowSec, Collections.<Integer, Long>emptyMap());
    }

    /**
     * Same, with the average buy price per item (for the projected profit of a sell and the realised profit of a
     * collect). The card's profit line is set for every type that can show one, and left null when it cannot be known.
     */
    static Suggestion toModelSuggestion(com.flipassistant.engine.Suggestion s, List<Slot> slots, PriceStore store,
                                        int id, long nowSec, Map<Integer, Long> avgBuyByItem) {
        return EngineAdapter.toModelSuggestion(s, slots, store, id, nowSec, avgBuyByItem, 0L);
    }
}
