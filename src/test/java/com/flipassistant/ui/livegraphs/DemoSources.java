package com.flipassistant.ui.livegraphs;

import com.flipassistant.alch.AlchFinder;
import com.flipassistant.alch.AlchStats;
import com.flipassistant.alch.DemoAlchData;
import com.flipassistant.model.FlipStatus;
import com.flipassistant.model.FlipV2;
import com.flipassistant.model.ItemIdName;
import com.flipassistant.model.ItemPrice;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferManager;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.prices.PriceStore;
import com.flipassistant.ui.graph.model.Data;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * A made-up market for the demo screenshots: real item names and ids, invented prices, volumes and offers. Nothing
 * here reads a file, the network or the RuneLite client. Used by {@link LiveGraphsDemo}.
 */
public final class DemoSources implements LiveGraphsWindow.Sources {

    /** One invented item: current instant-sell (low) and instant-buy (high) price, drift over a day, limits. */
    static final class Item {
        final int id;
        final String name;
        final int low;
        final int high;
        final double drift;
        final int limit;
        final int alch;
        final int volumePerHour;

        Item(int id, String name, int low, int high, double drift, int limit, int alch, int volumePerHour) {
            this.id = id;
            this.name = name;
            this.low = low;
            this.high = high;
            this.drift = drift;
            this.limit = limit;
            this.alch = alch;
            this.volumePerHour = volumePerHour;
        }
    }

    static final int WHIP = 4151;
    static final int DRAGON_BONES = 536;
    static final int NATURE_RUNE = 561;
    static final int ZULRAH_SCALES = 12934;

    private final Map<Integer, Item> items = new LinkedHashMap<>();
    private final long nowSec = Instant.now().getEpochSecond();

    public DemoSources() {
        add(new Item(WHIP, "Abyssal whip", 1_478_000, 1_512_000, 0.012, 70, 72, 38));
        add(new Item(DRAGON_BONES, "Dragon bones", 2_846, 2_934, -0.018, 7500, 0, 5_400));
        add(new Item(NATURE_RUNE, "Nature rune", 148, 154, 0.004, 25_000, 0, 41_000));
        add(new Item(ZULRAH_SCALES, "Zulrah's scales", 168, 176, 0.021, 20_000, 0, 28_500));
        add(new Item(385, "Shark", 782, 809, -0.009, 10_000, 0, 9_800));
        add(new Item(207, "Ranarr weed", 6_340, 6_640, 0.016, 13_000, 0, 3_100));
        add(new Item(2, "Cannonball", 188, 195, -0.006, 11_000, 0, 33_000));
        add(new Item(6685, "Saradomin brew(4)", 6_120, 6_260, 0.008, 2_000, 0, 2_700));
        add(new Item(12695, "Super combat potion(4)", 11_240, 11_420, -0.011, 2_000, 0, 1_050));
        add(new Item(1513, "Magic logs", 1_184, 1_212, 0.007, 12_000, 0, 6_900));
        add(new Item(1127, "Rune platebody", 36_870, 37_540, 0.003, 125, 38_400, 410));
        add(new Item(1201, "Rune kiteshield", 19_540, 19_980, -0.004, 125, 21_120, 520));
        add(new Item(11840, "Dragon boots", 58_090, 59_300, 0.002, 8, 60_000, 95));
    }

    private void add(Item i) {
        items.put(i.id, i);
    }

    /** The ids the demo window pins (the Pinned column). */
    static List<Integer> pinned() {
        return List.of(NATURE_RUNE, ZULRAH_SCALES, 6685, 1127, 1513, 2, 1201, 11840);
    }

    long nowSec() {
        return nowSec;
    }

    // ---------------------------------------------------------------- prices

    @Override
    public void fetchGraph(int itemId, Consumer<ItemPrice> callback) {
        Item it = items.get(itemId);
        if (it == null) {
            callback.accept(null);
            return;
        }
        callback.accept(new ItemPrice(it.high, it.low, "", series(it)));
    }

    private static double wave(Item it, int t) {
        return 0.010 * Math.sin(t / 9_000.0 + it.id) + 0.006 * Math.sin(t / 2_100.0 + it.id * 3.0);
    }

    /** The price at a time: a slow wave, a day drift and a little noise, ending exactly at the current price. */
    private static long price(Item it, boolean isLow, int t, int now, Random noise) {
        double base = isLow ? it.low : it.high;
        double age = (now - t) / 86_400.0;
        double jitter = t >= now ? 0 : (noise.nextDouble() - 0.5) * 0.0015;
        double factor = 1.0 - it.drift * age + (wave(it, t) - wave(it, now)) + jitter;
        return Math.max(1, Math.round(base * factor));
    }

    /** The chart data of an item (for the side panel graph); null for an item the demo does not know. */
    public Data graphData(int itemId) {
        Item it = items.get(itemId);
        return it == null ? null : series(it);
    }

    /** The invented offers of the 8 GE slots and their item names. */
    public static Offer[] slots() {
        return new DemoSources().offerSnapshot();
    }

    public static String[] slotNames() {
        return new DemoSources().offerNameSnapshot();
    }

    public static List<FlipV2> flips() {
        return new DemoSources().recentFlips(0);
    }

    private Data series(Item it) {
        int now = (int) nowSec;
        Random r = new Random(it.id * 31L);
        Data d = new Data();
        d.itemId = it.id;
        d.name = it.name;
        d.sellPrice = it.high;
        d.buyPrice = it.low;
        d.dailyVolume = it.volumePerHour * 24.0;

        // last 3 hours, one point every 5 minutes (on the same times as the volume bars)
        int n = 36;
        d.lowLatestTimes = new int[n];
        d.lowLatestPrices = new long[n];
        d.highLatestTimes = new int[n];
        d.highLatestPrices = new long[n];
        for (int i = 0; i < n; i++) {
            int t = (now / 300) * 300 - (n - 1 - i) * 300;
            d.lowLatestTimes[i] = t;
            d.lowLatestPrices[i] = price(it, true, t, now, r);
            d.highLatestTimes[i] = t;
            d.highLatestPrices[i] = price(it, false, t, now, r);
        }
        d.lowLatestPrices[n - 1] = it.low;
        d.highLatestPrices[n - 1] = it.high;

        // 5 minute averages for the last 2 days
        int m = 2 * 288;
        d.low5mTimes = new int[m];
        d.low5mPrices = new long[m];
        d.high5mTimes = new int[m];
        d.high5mPrices = new long[m];
        d.volume5mTimes = new int[m];
        d.volume5mLows = new int[m];
        d.volume5mHighs = new int[m];
        for (int i = 0; i < m; i++) {
            int t = (now / 300) * 300 - (m - 1 - i) * 300;
            d.low5mTimes[i] = t;
            d.low5mPrices[i] = price(it, true, t, now, r);
            d.high5mTimes[i] = t;
            d.high5mPrices[i] = price(it, false, t, now, r);
            d.volume5mTimes[i] = t;
            double share = it.volumePerHour / 12.0;
            d.volume5mLows[i] = (int) Math.round(share * (0.3 + r.nextDouble() * 0.5));
            d.volume5mHighs[i] = (int) Math.round(share * (0.3 + r.nextDouble() * 0.5));
        }

        // hourly averages for 2 weeks
        int h = 14 * 24;
        d.low1hTimes = new int[h];
        d.low1hPrices = new long[h];
        d.high1hTimes = new int[h];
        d.high1hPrices = new long[h];
        d.volume1hTimes = new int[h];
        d.volume1hLows = new int[h];
        d.volume1hHighs = new int[h];
        for (int i = 0; i < h; i++) {
            int t = (now / 3600) * 3600 - (h - 1 - i) * 3600;
            d.low1hTimes[i] = t;
            d.low1hPrices[i] = price(it, true, t, now, r);
            d.high1hTimes[i] = t;
            d.high1hPrices[i] = price(it, false, t, now, r);
            d.volume1hTimes[i] = t;
            d.volume1hLows[i] = (int) Math.round(it.volumePerHour * (0.2 + r.nextDouble() * 0.5));
            d.volume1hHighs[i] = (int) Math.round(it.volumePerHour * (0.2 + r.nextDouble() * 0.5));
        }
        return d;
    }

    @Override
    public PriceStore.Latest latest(int itemId) {
        Item it = items.get(itemId);
        if (it == null) {
            return null;
        }
        return new PriceStore.Latest(it.high, nowSec - 40, it.low, nowSec - 25);
    }

    @Override
    public String nameOf(int itemId) {
        Item it = items.get(itemId);
        return it == null ? null : it.name;
    }

    @Override
    public Collection<ItemIdName> allItems() {
        List<ItemIdName> out = new ArrayList<>();
        for (Item it : items.values()) {
            out.add(new ItemIdName(it.id, it.name));
        }
        return out;
    }

    @Override
    public Integer highAlch(int itemId) {
        Item it = items.get(itemId);
        return it == null || it.alch == 0 ? null : it.alch;
    }

    @Override
    public Integer buyLimit(int itemId) {
        Item it = items.get(itemId);
        return it == null ? null : it.limit;
    }

    // ---------------------------------------------------------------- icons

    @Override
    public Image icon(int itemId) {
        if (itemId == 995) {
            return coin();
        }
        Item it = items.get(itemId);
        String name = it == null ? null : it.name;
        if (name == null) {
            for (AlchFinder.Row row : DemoAlchData.searchRows()) {
                if (row.itemId == itemId) {
                    name = row.name;
                }
            }
        }
        String initial = name == null ? "?" : name.substring(0, 1);
        return placeholder(initial);
    }

    @Override
    public Image coinIcon() {
        return coin();
    }

    /** A neutral rounded square with the item's first letter; not a game sprite. */
    public static BufferedImage placeholder(String letter) {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x4a4a4a));
        g.fillRoundRect(2, 2, 28, 28, 8, 8);
        g.setColor(new Color(0x6b6b6b));
        g.setStroke(new BasicStroke(1.5f));
        g.drawRoundRect(2, 2, 28, 28, 8, 8);
        g.setColor(new Color(0xc8c8c8));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        int w = g.getFontMetrics().stringWidth(letter);
        g.drawString(letter, 16 - w / 2, 22);
        g.dispose();
        return img;
    }

    public static BufferedImage coin() {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0xd9a21b));
        g.fillOval(3, 3, 26, 26);
        g.setColor(new Color(0xf3cf5a));
        g.setStroke(new BasicStroke(2f));
        g.drawOval(6, 6, 20, 20);
        g.dispose();
        return img;
    }

    // ---------------------------------------------------------------- the player

    @Override
    public Long accountHash() {
        return 424242L;
    }

    @Override
    public List<FlipV2> recentFlips(long now) {
        List<FlipV2> out = new ArrayList<>();
        out.add(flip(NATURE_RUNE, 5_000, 149, 159, 4 * 60, "Nature rune"));
        out.add(flip(ZULRAH_SCALES, 4_200, 169, 180, 9 * 60, "Zulrah's scales"));
        out.add(flip(385, 1_000, 783, 826, 13 * 60, "Shark"));
        return out;
    }

    private FlipV2 flip(int itemId, int qty, long buy, long sell, int agoSec, String name) {
        long received = sell * qty;
        long tax = Math.round(received * 0.02);
        FlipV2 f = new FlipV2();
        f.setId(UUID.nameUUIDFromBytes(name.getBytes()));
        f.setAccountId(1);
        f.setItemId(itemId);
        f.setOpenedQuantity(qty);
        f.setClosedQuantity(qty);
        f.setSpent(buy * qty);
        f.setTaxPaid(tax);
        f.setReceivedPostTax(received - tax);
        f.setProfit(received - tax - buy * qty);
        f.setStatus(FlipStatus.FINISHED);
        f.setOpenedTime((int) nowSec - agoSec - 1_800);
        f.setClosedTime((int) nowSec - agoSec);
        f.setCachedItemName(name);
        return f;
    }

    @Override
    public List<String> readLogLines(long accountHash) {
        return new ArrayList<>();
    }

    @Override
    public Offer[] offerSnapshot() {
        Offer[] slots = new Offer[8];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = Offer.getEmptyOffer(i);
        }
        slots[0] = new Offer(OfferStatus.BUY, WHIP, 1_479_000, 12, 12 * 1_478_000L / 2, 6, 0, true, true);
        slots[1] = new Offer(OfferStatus.SELL, DRAGON_BONES, 2_931, 3_000, 2_931L * 1_150, 1_150, 1, true, true);
        slots[2] = new Offer(OfferStatus.BUY, 12695, 11_245, 150, 11_245L * 40, 40, 2, true, true);
        return slots;
    }

    @Override
    public String[] offerNameSnapshot() {
        String[] names = new String[8];
        names[0] = "Abyssal whip";
        names[1] = "Dragon bones";
        names[2] = "Super combat potion(4)";
        return names;
    }

    @Override
    public Runnable addOfferListener(OfferManager.SlotOfferListener listener) {
        return () -> { };
    }

    @Override
    public Runnable addFillListener(Runnable listener) {
        return () -> { };
    }

    // ---------------------------------------------------------------- alch

    @Override
    public List<AlchFinder.Row> alchRows(long now) {
        return DemoAlchData.rows();
    }

    @Override
    public List<AlchFinder.Row> alchSearchRows(long now) {
        return DemoAlchData.searchRows();
    }

    @Override
    public AlchStats.Snapshot alchStats(long accountHash) {
        return DemoAlchData.stats();
    }

    @Override
    public long alchVersion() {
        return 1;
    }

    @Override
    public void resetAlchSession() {
    }
}
