package com.flipassistant.local;

import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Holding;
import com.flipassistant.engine.Horizon;
import com.flipassistant.engine.Market;
import com.flipassistant.engine.ItemMarket;
import com.flipassistant.engine.ReasonCode;
import com.flipassistant.model.AccountStatus;
import com.flipassistant.model.AccountSuggestionPreferences;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.RSItem;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionType;
import com.flipassistant.model.StatusOfferList;
import com.flipassistant.prices.PriceStore;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Total capital, the bank coins toggle, and the "Withdraw N gp from bank first" note. */
public class TotalCapitalTest {

    private static final long NOW = 1_000_000L;
    private static final int WHIP = 4151;

    private static Market emptyMarket() {
        return new Market(NOW, Collections.<ItemMarket>emptyList());
    }

    /**
     * 1,000,000 carried, 200,000 uncollected, a buy of 100 at 1,000 with 40 filled (60,000 still locked), and 50
     * whips held that were bought at 2,000 (100,000).
     */
    private static Account account(long bankCoins) {
        StatusOfferList offers = new StatusOfferList();
        offers.set(0, new Offer(OfferStatus.BUY, 560, 1000, 100, 40_000, 40, 0, true, false));
        return EngineAdapterOverloads.buildAccount(emptyMarket(), 1_000_000, Collections.singletonMap(995, 200_000L), offers,
                null, Collections.<Integer>emptySet(), Arrays.asList(new Holding(WHIP, 50, 2000)),
                Collections.<Integer, BuyLimitUsage>emptyMap(), 0, true, NOW,
                Collections.<Integer, Long>emptyMap(), Collections.<Integer, Long>emptyMap(), null, bankCoins);
    }

    // ---------------------------------------------------------------- the total-capital maths

    @Test
    public void totalCapitalWithBankCoinsOn() {
        Account a = account(3_000_000);
        assertEquals(4_200_000, a.cash); // 1,000,000 carried + 200,000 uncollected + 3,000,000 bank
        assertEquals(3_000_000, a.bankCoins);
        // cash + 60,000 locked in the buy + 100,000 of whips at their buy price
        assertEquals(4_200_000 + 60_000 + 100_000, a.totalCapital);
    }

    @Test
    public void totalCapitalWithBankCoinsOff() {
        Account a = account(0);
        assertEquals(1_200_000, a.cash);
        assertEquals(1_200_000 + 60_000 + 100_000, a.totalCapital);
        assertEquals(1_000_000, a.carriedCash());
    }

    @Test
    public void bankNeverSeenCountsNoBankCoins() {
        AccountStatus status = new AccountStatus(); // bank state not loaded
        assertFalse(EngineAdapter.bankSeen(status));
        // computeSuggestion hands the engine 0 bank coins when the bank was not seen, even with the toggle on
        assertEquals(0, EngineAdapter.bankCoins(status.getBankInventory()));
        Account a = account(0);
        assertEquals(1_360_000, a.totalCapital);
    }

    @Test
    public void bankCoinsAreCoinsPlusPlatinumTokens() {
        AccountStatus status = new AccountStatus();
        Map<Integer, Integer> bank = new HashMap<>();
        bank.put(995, 2_000_000);
        bank.put(13204, 3); // 3,000 gp
        bank.put(WHIP, 5);
        status.setBankAvailable(true);
        status.setBankInventory(bank);
        assertTrue(EngineAdapter.bankSeen(status));
        assertEquals(2_003_000, EngineAdapter.bankCoins(status.getBankInventory()));
    }

    @Test
    public void capitalViewAddsBankCoinsOnlyWhenOnAndSeen() {
        EngineAdapter.CapitalView seen = new EngineAdapter.CapitalView(8_000_000, 3_200_000, true);
        assertEquals(11_200_000, seen.totalCapital(true));
        assertEquals(8_000_000, seen.totalCapital(false));
        EngineAdapter.CapitalView unseen = new EngineAdapter.CapitalView(8_000_000, 0, false);
        assertEquals(8_000_000, unseen.totalCapital(true));
    }

    @Test
    public void useBankCoinsDefaultsToOn() {
        assertTrue(new AccountSuggestionPreferences().isUseBankCoins());
    }

    // ---------------------------------------------------------------- the withdraw note

    private static com.flipassistant.engine.Suggestion engineBuy(long price, long qty) {
        return new com.flipassistant.engine.Suggestion(com.flipassistant.engine.SuggestionType.BUY, WHIP, price, qty,
                Horizon.QUICK, 10_000, 0.5, 1.0, ReasonCode.BEST_CANDIDATE);
    }

    private static Account carrying(long carried, long bankCoins) {
        return new Account(carried + bankCoins, Collections.<com.flipassistant.engine.Slot>emptyList(),
                Collections.<Holding>emptyList(), Collections.<Integer, BuyLimitUsage>emptyMap(), 0, 8, 0, bankCoins,
                carried + bankCoins);
    }

    @Test
    public void withdrawIsTheCostBeyondTheCarriedCoins() {
        // 3,000 x 1,000 = 3,000,000; carrying 1,000,000 with 5,000,000 in the bank
        assertEquals(2_000_000, EngineAdapter.withdrawGp(engineBuy(1000, 3000), carrying(1_000_000, 5_000_000)));
    }

    @Test
    public void noWithdrawWhenTheCarriedCoinsCoverTheBuy() {
        assertEquals(0, EngineAdapter.withdrawGp(engineBuy(1000, 3000), carrying(4_000_000, 5_000_000)));
        assertEquals(0, EngineAdapter.withdrawGp(engineBuy(1000, 3000), carrying(3_000_000, 5_000_000)));
    }

    @Test
    public void noWithdrawWithoutBankCoinsOrForOtherTypes() {
        // bank off or not seen: no bank coins counted, so the old behaviour stands
        assertEquals(0, EngineAdapter.withdrawGp(engineBuy(1000, 3000), carrying(1_000_000, 0)));
        com.flipassistant.engine.Suggestion sell = new com.flipassistant.engine.Suggestion(
                com.flipassistant.engine.SuggestionType.SELL, WHIP, 1000, 3000, Horizon.QUICK, 0, 0, 1.0,
                ReasonCode.SELL_HELD);
        assertEquals(0, EngineAdapter.withdrawGp(sell, carrying(0, 5_000_000)));
    }

    private static PriceStore storeWithWhip() {
        PriceStore store = new PriceStore();
        Map<Integer, PriceStore.ItemMapping> mapping = new HashMap<>();
        mapping.put(WHIP, new PriceStore.ItemMapping(WHIP, "Abyssal whip", true, 70, 0, 0, 0, "x.png"));
        store.putMapping(mapping);
        Map<Integer, PriceStore.Latest> latest = new HashMap<>();
        latest.put(WHIP, new PriceStore.Latest(1100, NOW - 60, 1000, NOW - 90));
        store.putLatest(latest);
        Map<Integer, PriceStore.Bucket> hour = new HashMap<>();
        hour.put(WHIP, new PriceStore.Bucket(NOW - 3600, 1090, 1000, 1010, 1000));
        store.putOneHour(hour);
        return store;
    }

    @Test
    public void theMessageCarriesTheWithdrawNoteAndTheBuyStaysABuy() {
        Suggestion s = EngineAdapter.toModelSuggestion(engineBuy(1000, 3000), Collections.<com.flipassistant.engine.Slot>emptyList(),
                storeWithWhip(), 7, NOW, Collections.<Integer, Long>emptyMap(), 2_000_000);
        assertEquals(SuggestionType.BUY, s.getType());
        assertEquals(WHIP, s.getItemId());
        assertEquals(3000, s.getQuantity());
        assertEquals(2_000_000, s.getWithdrawGp());
        assertTrue(s.getMessage(), s.getMessage().contains("Withdraw 2,000,000 gp from bank first"));
        assertTrue(s.getMessage().contains("<br>Best flip right now"));
    }

    @Test
    public void noNoteWhenNothingIsNeeded() {
        Suggestion s = EngineAdapter.toModelSuggestion(engineBuy(1000, 3000), Collections.<com.flipassistant.engine.Slot>emptyList(),
                storeWithWhip(), 7, NOW, Collections.<Integer, Long>emptyMap(), 0);
        assertTrue(s.getMessage(), s.getMessage().endsWith("<br>Best flip right now"));
        assertEquals(0, s.getWithdrawGp());
    }

    @Test
    public void aBuyWaitingOnAWithdrawalIsNotACollectNeeded() {
        AccountStatus status = new AccountStatus();
        status.getInventory().add(new RSItem(995, 1_000_000));
        Suggestion s = new Suggestion();
        s.setType(SuggestionType.BUY);
        s.setItemId(WHIP);
        s.setPrice(1000);
        s.setQuantity(3000);
        // short of gp in the bag and no withdraw note: the old rule says collect first
        assertTrue(status.isCollectNeeded(s, false));
        // the same buy with the withdraw note stays a buy
        s.setWithdrawGp(2_000_000);
        assertFalse(status.isCollectNeeded(s, false));
    }
}
