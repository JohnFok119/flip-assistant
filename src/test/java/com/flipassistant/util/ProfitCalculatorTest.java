package com.flipassistant.util;

import com.flipassistant.local.LocalTradeTracker;
import com.flipassistant.model.OfferManager;
import com.flipassistant.model.SavedOffer;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionType;
import com.google.gson.Gson;
import net.runelite.api.Client;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.ItemComposition;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Proxy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ProfitCalculatorTest {
    private static final long ACC = 77L;
    private static final int WHIP = 4151;

    private LocalTradeTracker tracker;
    private SavedOffer sellOffer;
    private SavedOffer secondSellOffer;
    private ProfitCalculator calc;

    @Before
    public void setUp() {
        tracker = new LocalTradeTracker(new Gson());
        sellOffer = null;
        secondSellOffer = null;
        ItemComposition whip = (ItemComposition) Proxy.newProxyInstance(ItemComposition.class.getClassLoader(),
                new Class<?>[]{ItemComposition.class}, (p, m, a) -> m.getName().equals("getName") ? "Abyssal whip" : null);
        Client client = (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class},
                (p, m, a) -> {
                    switch (m.getName()) {
                        case "getAccountHash": return ACC;
                        case "getItemDefinition": return (Integer) a[0] == WHIP ? whip : null;
                        default: return null;
                    }
                });
        OfferManager offers = new OfferManager(null, null, null) {
            @Override
            public synchronized SavedOffer loadOffer(Long accountHash, Integer slot) {
                return slot == 3 ? sellOffer : slot == 5 ? secondSellOffer : null;
            }
        };
        calc = new ProfitCalculator(client, offers, tracker);
    }

    private static Suggestion sellSuggestion(int itemId, int quantity) {
        Suggestion s = new Suggestion();
        s.setType(SuggestionType.SELL);
        s.setItemId(itemId);
        s.setPrice(150);
        s.setQuantity(quantity);
        return s;
    }

    private void saveSell() {
        sellOffer = new SavedOffer();
        sellOffer.setItemId(WHIP);
        sellOffer.setPrice(150);
        sellOffer.setTotalQuantity(4);
        sellOffer.setState(GrandExchangeOfferState.SELLING);
    }

    @Test
    public void profitPerItemUsesTrackerAverageBuy() {
        tracker.recordBuy(ACC, WHIP, 10, 1000, 1000L);
        assertEquals(Long.valueOf(ProfitCalculator.getPostTaxPrice(WHIP, 150) - 100), calc.calculateProfitPerItem(WHIP, 150));
    }

    @Test
    public void profitPerItemIsNullWithoutBuy() {
        assertNull(calc.calculateProfitPerItem(WHIP, 150));
    }

    @Test
    public void sellSuggestionCostBasis() {
        tracker.recordBuy(ACC, WHIP, 10, 1000, 1000L);
        assertEquals(Long.valueOf(400), calc.calculateSuggestionCostBasis(sellSuggestion(WHIP, 4)));
    }

    @Test
    public void slotProfitAndProfitByItemName() {
        tracker.recordBuy(ACC, WHIP, 10, 1000, 1000L);
        saveSell();
        long expected = (ProfitCalculator.getPostTaxPrice(WHIP, 150) - 100) * 4;
        assertEquals(Long.valueOf(expected), calc.calculateSlotProfit(3));
        assertEquals(Long.valueOf(expected), calc.getProfitByItemName("Abyssal whip", 4));
        assertNull(calc.getProfitByItemName("Other item", 4));
    }

    @Test
    public void profitByItemNamePicksTheSlotWithTheSameQuantity() {
        tracker.recordBuy(ACC, WHIP, 10, 1000, 1000L);
        saveSell();
        secondSellOffer = new SavedOffer();
        secondSellOffer.setItemId(WHIP);
        secondSellOffer.setPrice(200);
        secondSellOffer.setTotalQuantity(6);
        secondSellOffer.setState(GrandExchangeOfferState.SELLING);
        long first = (ProfitCalculator.getPostTaxPrice(WHIP, 150) - 100) * 4;
        long second = (ProfitCalculator.getPostTaxPrice(WHIP, 200) - 100) * 6;
        assertEquals(Long.valueOf(first), calc.getProfitByItemName("Abyssal whip", 4));
        assertEquals(Long.valueOf(second), calc.getProfitByItemName("Abyssal whip", 6));
        // a quantity that matches neither slot falls back to the first one
        assertEquals(Long.valueOf(first), calc.getProfitByItemName("Abyssal whip", -1));
    }

    @Test
    public void slotProfitUsesThePriceKeptAfterAFullSell() {
        tracker.recordBuy(ACC, WHIP, 4, 400, 1000L);
        tracker.recordSell(ACC, WHIP, 4);
        saveSell();
        assertEquals(Long.valueOf((ProfitCalculator.getPostTaxPrice(WHIP, 150) - 100) * 4), calc.calculateSlotProfit(3));
    }

    @Test
    public void profitByItemNameIsNullWithoutBuy() {
        saveSell();
        assertNull(calc.getProfitByItemName("Abyssal whip", 4));
    }

    @Test
    public void postTaxPriceForExemptItemReturnsOriginalPrice() {
        int itemId = 13190;
        int price = 1000;
        assertEquals(price, ProfitCalculator.getPostTaxPrice(itemId, price));
    }

    @Test
    public void postTaxPriceNormalItem() {
        int itemId = 9999;
        int price = 1000;
        assertEquals(980, ProfitCalculator.getPostTaxPrice(itemId, price));
    }

    @Test
    public void postTaxPriceAboveCap() {
        int itemId = 9999;
        int price = 600000000;
        assertEquals(595000000, ProfitCalculator.getPostTaxPrice(itemId, price));
    }

    @Test
    public void postTaxPriceCheapItem() {
        int itemId = 13190;
        int price = 67;
        assertEquals(price, ProfitCalculator.getPostTaxPrice(itemId, price));
    }
}
