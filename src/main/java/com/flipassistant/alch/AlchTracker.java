package com.flipassistant.alch;

import com.flipassistant.local.LocalTradeTracker;
import com.flipassistant.prices.PriceStore;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Skill;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.StatChanged;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.time.Instant;

/**
 * Watches the player cast High Level Alchemy and prices each cast (see {@link AlchCast#price}). It only observes:
 * it never calls {@code menuAction}, never consumes an event and never casts for the player.
 *
 * <p>The pairing is the one the "High Alchemy Tracker" plugin uses: a click on "Cast" with the High Level Alchemy
 * spell on an item is remembered, and the next rise of Magic XP a few ticks later counts it as one cast of that item.
 * A click that is followed by no XP (no runes, wrong item) is dropped when it gets too old.
 *
 * <p>All three entry points run on the client thread and do only in-memory work; the file is written by {@link AlchStats}.
 */
@Slf4j
@Singleton
public class AlchTracker {

    /** The nature rune. */
    public static final int NATURE_RUNE_ID = 561;

    /** The Magic XP rise must come within this many game ticks of the click. */
    static final int MAX_TICKS_BETWEEN_CLICK_AND_XP = 4;

    private static final String SPELL_NAME = "High Level Alchemy";
    private static final String CAST_OPTION = "Cast";

    /**
     * The pure pairing of a click and the Magic XP rise that follows it. Ticks are any increasing number.
     * The first XP value ever seen only sets the baseline (RuneLite sends every skill's XP at login).
     */
    static final class CastPairer {
        private int pendingItemId = -1;
        private int pendingTick;
        private int lastMagicXp = -1;

        /**
         * A "Cast" click of the High Level Alchemy spell on an item. {@code currentMagicXp} is the XP before the cast;
         * it is the baseline when no XP value has been seen yet (the plugin was started while logged in).
         */
        void onAlchClick(int itemId, int tick, int currentMagicXp) {
            if (lastMagicXp < 0 && currentMagicXp >= 0) {
                lastMagicXp = currentMagicXp;
            }
            if (itemId > 0) {
                pendingItemId = itemId;
                pendingTick = tick;
            }
        }

        /** The Magic XP is now {@code xp}. Returns the item that was cast, or -1 when this XP rise is not an alch. */
        int onMagicXp(int xp, int tick) {
            int previous = lastMagicXp;
            lastMagicXp = xp;
            if (previous < 0 || xp <= previous) {
                return -1;
            }
            int item = pendingItemId;
            boolean fresh = item > 0 && tick - pendingTick >= 0 && tick - pendingTick <= MAX_TICKS_BETWEEN_CLICK_AND_XP;
            pendingItemId = -1;
            return fresh ? item : -1;
        }

        /** Forget a click that is waiting for its XP (the baseline stays: a later login only ever sets it again). */
        void clearPending() {
            pendingItemId = -1;
        }
    }

    /** True when the click is "Cast" with High Level Alchemy. {@code selectedWidgetId} is the spell widget the client has selected, or -1. */
    static boolean isAlchCast(String option, String target, int selectedWidgetId) {
        if (!CAST_OPTION.equals(option)) {
            return false;
        }
        if (selectedWidgetId == InterfaceID.MagicSpellbook.HIGH_ALCHEMY) {
            return true;
        }
        // the target reads "<col=00ff00>High Level Alchemy</col><col=ffffff> -> <col=ff9040>Rune scimitar</col>"
        String plain = target == null ? "" : target.replaceAll("<[^>]*>", "").trim();
        return plain.startsWith(SPELL_NAME);
    }

    private final Client client;
    private final PriceStore priceStore;
    private final LocalTradeTracker localTradeTracker;
    private final AlchStats stats;
    private final CastPairer pairer = new CastPairer();

    @Inject
    public AlchTracker(Client client, PriceStore priceStore, LocalTradeTracker localTradeTracker, AlchStats stats) {
        this.client = client;
        this.priceStore = priceStore;
        this.localTradeTracker = localTradeTracker;
        this.stats = stats;
    }

    /** A menu click. Remembers the item when it is High Level Alchemy being cast on an item. Observe only. */
    public void onMenuOptionClicked(MenuOptionClicked event) {
        try {
            net.runelite.api.widgets.Widget selected = client.getSelectedWidget();
            if (!isAlchCast(event.getMenuOption(), event.getMenuTarget(), selected == null ? -1 : selected.getId())) {
                return;
            }
            int itemId = clickedItemId(event);
            if (itemId > 0) {
                pairer.onAlchClick(unnote(itemId), client.getTickCount(), client.getSkillExperience(Skill.MAGIC));
            }
        } catch (RuntimeException e) {
            log.debug("could not read an alchemy click", e);
        }
    }

    /** A skill changed. A Magic XP rise that follows an alchemy click counts one cast. */
    public void onStatChanged(StatChanged event) {
        if (event.getSkill() != Skill.MAGIC) {
            return;
        }
        try {
            int itemId = pairer.onMagicXp(event.getXp(), client.getTickCount());
            if (itemId > 0) {
                countCast(itemId);
            }
        } catch (RuntimeException e) {
            log.warn("could not count an alchemy cast", e);
        }
    }

    /** The game reached LOGGED_IN (also after a loading screen): reads the account's all-time log once, in the background. */
    public void onLoggedIn() {
        long account = client.getAccountHash();
        if (account > 0) {
            stats.loadAsync(account);
        }
    }

    /** Back at the login screen: the session is over, the next login starts a new one. */
    public void onLogout() {
        pairer.clearPending();
        stats.resetSession();
    }

    private void countCast(int itemId) {
        long account = client.getAccountHash();
        if (!com.flipassistant.local.LocalTradeTracker.isUsableAccount(account)) {
            return;
        }
        PriceStore.ItemMapping mapping = priceStore.getMapping(itemId);
        long highalch = 0;
        ItemComposition composition = client.getItemDefinition(itemId);
        if (composition != null) {
            highalch = composition.getHaPrice();
        }
        if (highalch <= 0 && mapping != null) {
            highalch = mapping.highalch;
        }
        if (highalch <= 0) {
            return; // not an item that can be alched, so this XP was something else
        }
        PriceStore.Latest latest = priceStore.getLatest(itemId);
        PriceStore.Latest nature = priceStore.getLatest(NATURE_RUNE_ID);
        Long tracked = localTradeTracker.averageBuyPrices(account).get(itemId);
        AlchCast cast = AlchCast.price(Instant.now().getEpochSecond(), itemId, highalch, tracked,
                latest == null ? null : latest.low, nature == null ? null : nature.low);
        stats.record(account, cast);
        // the item is gone: stop suggesting it for sale. Not a sale, so no proceeds and no flip.
        localTradeTracker.recordConsumed(account, itemId, 1);
    }

    /** The item the spell was cast on: read from the inventory slot that was clicked, else the event's own item id. */
    private int clickedItemId(MenuOptionClicked event) {
        if (event.getParam1() == InterfaceID.Inventory.ITEMS) {
            ItemContainer inventory = client.getItemContainer(InventoryID.INV);
            if (inventory != null) {
                Item item = inventory.getItem(event.getParam0());
                if (item != null && item.getId() > 0) {
                    return item.getId();
                }
            }
        }
        return event.getItemId();
    }

    /** A noted item id becomes the item itself. */
    private int unnote(int itemId) {
        ItemComposition composition = client.getItemDefinition(itemId);
        if (composition != null && composition.getNote() != -1) {
            return composition.getLinkedNoteId();
        }
        return itemId;
    }
}
