package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.controller.ItemController;
import com.flipassistant.controller.Persistance;
import com.flipassistant.engine.Horizon;
import com.flipassistant.local.NextUpEntry;
import com.flipassistant.log.HorizonSplit;
import com.flipassistant.model.FlipManager;
import com.flipassistant.model.FlipV2;
import com.flipassistant.model.LocalAccounts;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.OsrsLoginManager;
import com.flipassistant.model.SessionData;
import com.flipassistant.model.SessionManager;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.Transaction;
import com.flipassistant.ui.flipsdialog.FlipsDialogController;
import com.flipassistant.ui.livegraphs.DemoSources;
import com.flipassistant.ui.livegraphs.LiveGraphsDemo;
import com.flipassistant.ui.livegraphs.LiveGraphsWindow;
import com.google.gson.Gson;
import com.google.inject.Guice;
import com.google.inject.Injector;
import net.runelite.client.RuneLite;
import net.runelite.client.config.RuneLiteConfig;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.Filepath;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.text.NumberFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Paints the side panel of the plugin (the "Flip Assistant" tabs) from invented data. It is in the plugin's UI
 * package so it can reach the package-private pieces; the panels themselves are the real ones. Test scope: it uses
 * reflection and temp files, which the Plugin Hub rules only forbid in the plugin itself.
 */
public final class SidePanelDemo {

    /** The width of the RuneLite side bar. */
    static final int WIDTH = 242;
    static final String NAME = "DemoFlipper";
    static final long HASH = 424242L;

    private final ScheduledExecutorService executor = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "demo-side");
        t.setDaemon(true);
        return t;
    });
    private final FlipAssistantConfig config = defaultConfig();
    private final long now = Instant.now().getEpochSecond();

    private SidePanelDemo() {
    }

    /** The Flips tab with a buy suggestion on the card. */
    public static BufferedImage suggestion(double scale) throws Exception {
        BufferedImage[] out = new BufferedImage[1];
        Exception[] error = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                out[0] = new SidePanelDemo().buildShot(0, 890, scale);
            } catch (Exception e) {
                error[0] = e;
            }
        });
        if (error[0] != null) {
            throw error[0];
        }
        return out[0];
    }

    /** The Profit log tab with a session of invented flips. */
    public static BufferedImage stats(double scale) throws Exception {
        BufferedImage[] out = new BufferedImage[1];
        Exception[] error = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                out[0] = new SidePanelDemo().buildShot(1, 890, scale);
            } catch (Exception e) {
                error[0] = e;
            }
        });
        if (error[0] != null) {
            throw error[0];
        }
        return out[0];
    }

    /**
     * One moment of the demo flip (the README's GIF).
     *
     * @param card      the suggestion on the card
     * @param slot4     the offer in the fourth GE slot, null for empty
     * @param sold      true once the Ranarr weed flip is closed: it joins the flips and the session profit
     * @param profitLog true to show the Profit log tab instead of the Flips tab
     */
    public static BufferedImage step(Suggestion card, Offer slot4, boolean sold, boolean profitLog, int height,
            double scale) throws Exception {
        BufferedImage[] out = new BufferedImage[1];
        Exception[] error = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                SidePanelDemo demo = new SidePanelDemo();
                demo.card = card;
                demo.slot4 = slot4;
                demo.sold = sold;
                out[0] = demo.buildShot(profitLog ? 1 : 0, height, scale);
            } catch (Exception e) {
                error[0] = e;
            }
        });
        if (error[0] != null) {
            throw error[0];
        }
        return out[0];
    }

    // ---------------------------------------------------------------- the shot

    private Suggestion card = LiveGraphsDemo.suggestion();
    private Offer slot4;
    private boolean sold;


    private BufferedImage buildShot(int tab, int height, double scale) throws Exception {
        StatsPanelV2 statsPanel = statsPanel(true);
        SuggestionPanel cardPanel = suggestionPanel();
        FlipAssistantSidePanel sidePanel = new FlipAssistantSidePanel(cardPanel, statsPanel, null, null, config);
        statsPanel.refresh(true, true); // again, now that the header listens for the session profit
        JTabbedPane tabs = tabs(sidePanel);
        tabs.setComponentAt(0, scroll(flipsColumn(cardPanel)));
        tabs.setSelectedIndex(tab);
        return paint(sidePanel, height, scale);
    }

    // ---------------------------------------------------------------- the suggestion card

    private SuggestionPanel suggestionPanel() throws Exception {
        installInjector();
        ItemController items = new ItemController(null, null, null, new FuzzySearchScorer(), executor);
        PreferencesPanel preferences = new PreferencesPanel(null, null, items, null);
        PauseButton pause = new PauseButton(null, null);
        LiveGraphsWindow window = new LiveGraphsWindow(null, null, null);
        SuggestionPanel panel = new SuggestionPanel(config, null, null, null, pause, preferences, null, null, null,
                null, null, null, null, null, null, null, null, window, null, null);

        Suggestion s = card;
        NumberFormat formatter = NumberFormat.getNumberInstance();
        Method quantity = SuggestionPanel.class.getDeclaredMethod("quantityNameAndPrice", Suggestion.class, NumberFormat.class);
        quantity.setAccessible(true);
        Method profit = SuggestionPanel.class.getDeclaredMethod(s.isBuySuggestion()
                ? "formatExpectedProfitAndDuration" : "formatSellProfitLossAndDuration", Double.class, Double.class);
        profit.setAccessible(true);
        String text = "<html><center>" + (s.isBuySuggestion() ? "Buy" : "Sell") + quantity.invoke(null, s, formatter) + "</center></html>";
        String info = (String) profit.invoke(panel, s.getExpectedProfit(), s.getExpectedDuration());

        Class<?> snapshot = Class.forName("com.flipassistant.ui.SuggestionPanel$DisplaySnapshot");
        Class<?> mode = Class.forName("com.flipassistant.ui.SuggestionPanel$DisplayMode");
        Object builder = invoke(snapshot.getDeclaredMethod("builder"), null);
        builder = call(builder, "mode", enumConstant(mode, "SUGGESTION"));
        builder = call(builder, "text", text);
        builder = call(builder, "serverMessage", "");
        builder = call(builder, "additionalInfo", info);
        builder = call(builder, "showButtons", true);
        builder = call(builder, "suggestion", s);
        builder = call(builder, "horizon", s.getHorizon());
        builder = call(builder, "confidence", s.getConfidence());
        Object built = call(builder, "build");
        Method apply = SuggestionPanel.class.getDeclaredMethod("applyDisplaySnapshot", snapshot);
        apply.setAccessible(true);
        apply.invoke(panel, built);

        // no item sprite is fetched: a neutral placeholder stands in for it
        Field icon = SuggestionPanel.class.getDeclaredField("suggestionIcon");
        icon.setAccessible(true);
        JLabel label = (JLabel) icon.get(panel);
        label.setIcon(new ImageIcon(DemoSources.placeholder(s.getName().substring(0, 1))));
        label.setVisible(true);
        return panel;
    }

    private static Object call(Object target, String name, Object... args) throws Exception {
        for (Method m : target.getClass().getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                m.setAccessible(true);
                return m.invoke(target, args);
            }
        }
        throw new NoSuchMethodException(name);
    }

    private static Object invoke(Method m, Object target, Object... args) throws Exception {
        m.setAccessible(true);
        return m.invoke(target, args);
    }

    private static Object enumConstant(Class<?> type, String name) {
        for (Object c : type.getEnumConstants()) {
            if (((Enum<?>) c).name().equals(name)) {
                return c;
            }
        }
        throw new IllegalArgumentException(name);
    }

    /** The column the Flips tab holds, built from the real parts with invented data. */
    private JComponent flipsColumn(SuggestionPanel card) throws Exception {
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setBackground(ColorScheme.DARK_GRAY_COLOR);
        column.add(card);
        column.add(gap(6));

        DemoSources market = new DemoSources();
        GeSlotStrip strip = new GeSlotStrip(market::icon);
        Offer[] offers = DemoSources.slots();
        String[] names = DemoSources.slotNames();
        if (slot4 != null) {
            offers[3] = slot4;
            names[3] = "Ranarr weed";
        }
        for (int i = 0; i < offers.length; i++) {
            strip.onOffer(i, offers[i], names[i]);
        }
        column.add(strip);
        column.add(gap(2));

        NextUpPanel nextUp = new NextUpPanel();
        List<NextUpEntry> entries = new ArrayList<>(Arrays.asList(
                new NextUpEntry(1513, "Magic logs", 700, 1_186, 21_000, 0.9, 0.81, Horizon.SWING),
                new NextUpEntry(385, "Shark", 1_000, 783, 26_000, 0.5, 0.74, Horizon.QUICK),
                new NextUpEntry(2, "Cannonball", 4_500, 189, 18_000, 0.6, 0.69, Horizon.QUICK)));
        entries.removeIf(e -> e.itemId == this.card.getItemId()); // the card's item is not also next up
        nextUp.setEntries(entries);
        column.add(nextUp);
        column.add(gap(6));

        SessionSummaryPanel summary = new SessionSummaryPanel(config);
        summary.setSummary(new SessionSummary(sessionProfit(), trades().size(), 0.75));
        column.add(summary);
        column.add(gap(6));

        FlipsListPanel list = new FlipsListPanel(null, executor);
        List<FlipV2> flips = new ArrayList<>(DemoSources.flips());
        if (sold) {
            flips.add(0, DemoSources.ranarrFlip());
        }
        list.setFlips(flips, false);
        column.add(list);

        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(ColorScheme.DARK_GRAY_COLOR);
        top.add(column, BorderLayout.NORTH);
        return top;
    }

    private static Component gap(int height) {
        return Box.createRigidArea(new Dimension(MainPanel.CONTENT_WIDTH, height));
    }

    private static JScrollPane scroll(JComponent view) {
        JScrollPane scroll = new JScrollPane(view, JScrollPane.VERTICAL_SCROLLBAR_NEVER,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(ColorScheme.DARK_GRAY_COLOR);
        return scroll;
    }

    // ---------------------------------------------------------------- the Profit log tab

    private StatsPanelV2 statsPanel(boolean fill) throws Exception {
        java.nio.file.Path dir = Files.createTempDirectory("demo-shots");
        dir.toFile().deleteOnExit();
        Gson gson = new Gson();
        Persistance persistance = new Persistance(gson, Filepath.Unchecked.getRooted(dir));
        LocalAccounts accounts = new LocalAccounts(persistance, gson);
        int accountId = accounts.register(HASH, NAME);

        ItemController names = new ItemController(null, null, null, new FuzzySearchScorer(), executor) {
            @Override
            public String getItemName(Integer itemId) {
                String n = new DemoSources().nameOf(itemId);
                return n == null ? "Item " + itemId : n;
            }
        };
        FlipManager flips = new FlipManager(names);
        if (fill) {
            fillFlips(flips, accountId);
        }
        flips.setIntervalStartTime(0);

        OsrsLoginManager login = new OsrsLoginManager(null) {
            @Override
            public boolean isValidLoginState() {
                return true;
            }

            @Override
            public Long getAccountHash() {
                return HASH;
            }

            @Override
            public String getPlayerDisplayName() {
                return NAME;
            }
        };
        int sessionStart = (int) (now - 45 * 60);
        SessionManager session = new SessionManager(null, null, null, gson) {
            @Override
            public synchronized SessionData getCachedSessionData() {
                return new SessionData(sessionStart, 45 * 60 * 1000L, 9_400_000L);
            }
        };

        StatsPanelV2 panel = new StatsPanelV2(accounts, login, config, flips, session, null, inert(FlipsDialogController.class),
                null, null, null, executor);
        panel.resetIntervalDropdownToSession();
        panel.refresh(true, true);
        if (fill) {
            setSplit(panel);
        }
        return panel;
    }

    /** Eleven closed flips over the last forty minutes, from real buy and sell transactions of invented prices. */
    private void fillFlips(FlipManager flips, int accountId) {
        for (Object[] t : trades()) {
            int item = (Integer) t[0];
            int qty = (Integer) t[1];
            long sellTime = now - (Integer) t[4] * 60L;
            flips.applyTransaction(accountId, tx(OfferStatus.BUY, item, qty, (Long) t[2], sellTime - 90));
            flips.applyTransaction(accountId, tx(OfferStatus.SELL, item, qty, (Long) t[3], sellTime));
        }
    }

    /** The invented closed flips of the session: item, quantity, buy, sell, minutes ago it sold. */
    private List<Object[]> trades() {
        List<Object[]> out = new ArrayList<>(Arrays.asList(new Object[][] {
                {561, 5_000, 149L, 159L, 4},
                {12934, 4_200, 169L, 180L, 9},
                {385, 1_000, 783L, 826L, 13},
                {536, 300, 2_848L, 2_990L, 22},
                {1513, 700, 1_186L, 1_243L, 27},
                {207, 130, 6_341L, 6_720L, 31},
                {6685, 130, 6_130L, 6_330L, 35},
                {12695, 70, 11_245L, 11_530L, 38},
                {1127, 20, 36_890L, 38_150L, 40},
                {11840, 10, 58_100L, 57_300L, 41},
                {4151, 3, 1_470_000L, 1_512_000L, 42},
        }));
        if (sold) {
            out.add(0, new Object[] {207, 1_800, 6_341L, 6_503L, 0});
        }
        return out;
    }

    /** What those flips made after the 2% tax, so every panel in a picture shows the same total. */
    private long sessionProfit() {
        long sum = 0;
        for (Object[] t : trades()) {
            long sell = (Long) t[3];
            sum += (Integer) t[1] * (sell - sell * 2 / 100 - (Long) t[2]);
        }
        return sum;
    }

    private static Transaction tx(OfferStatus type, int itemId, int quantity, long price, long time) {
        Transaction t = new Transaction();
        t.setId(UUID.randomUUID());
        t.setType(type);
        t.setItemId(itemId);
        t.setPrice(price);
        t.setQuantity(quantity);
        t.setAmountSpent(price * quantity);
        t.setTimestamp(Instant.ofEpochSecond(time));
        return t;
    }

    /** The split box needs the suggestion log, which the demo does not have: fill it with invented totals. */
    private static void setSplit(StatsPanelV2 panel) throws Exception {
        Field f = StatsPanelV2.class.getDeclaredField("profitSplitPanel");
        f.setAccessible(true);
        ProfitSplitPanel split = (ProfitSplitPanel) f.get(panel);
        HorizonSplit.Result result = HorizonSplit.Result.empty();
        long[] profits = {58_000, 95_000, 21_000, 18_000};
        int[] counts = {4, 5, 1, 1};
        for (HorizonSplit.Bucket b : HorizonSplit.Bucket.values()) {
            result.get(b).profit = profits[b.ordinal()];
            result.get(b).flips = counts[b.ordinal()];
        }
        split.setResult(result);
    }

    /**
     * The settings panel's blocklist box asks RuneLite's injector for one setting. There is no client here, so a
     * small injector that knows only that setting is put in its place.
     */
    private static void installInjector() throws Exception {
        RuneLiteConfig runeLite = (RuneLiteConfig) Proxy.newProxyInstance(RuneLiteConfig.class.getClassLoader(),
                new Class<?>[] {RuneLiteConfig.class}, (proxy, method, args) -> method.getReturnType() == boolean.class ? Boolean.FALSE : null);
        Injector injector = Guice.createInjector(binder -> binder.bind(RuneLiteConfig.class).toInstance(runeLite));
        Field f = RuneLite.class.getDeclaredField("injector");
        f.setAccessible(true);
        f.set(null, injector);
    }

    /** An object made without running its constructor: it is only a click target the demo never clicks. */
    @SuppressWarnings("unchecked")
    private static <T> T inert(Class<T> type) throws Exception {
        Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        f.setAccessible(true);
        Object unsafe = f.get(null);
        return (T) unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, type);
    }

    // ---------------------------------------------------------------- painting

    private static JTabbedPane tabs(FlipAssistantSidePanel sidePanel) {
        for (Component c : sidePanel.getComponents()) {
            if (c instanceof JTabbedPane) {
                return (JTabbedPane) c;
            }
        }
        throw new IllegalStateException("no tabs");
    }

    private BufferedImage paint(FlipAssistantSidePanel sidePanel, int height, double scale) throws Exception {
        // let the background loads of the panels land before the picture is taken
        Thread.sleep(300);
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(ColorScheme.DARK_GRAY_COLOR);
        wrapper.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));
        wrapper.add(sidePanel, BorderLayout.CENTER);
        wrapper.setSize(WIDTH, height);
        layoutAll(wrapper);
        BufferedImage img = new BufferedImage((int) Math.round(WIDTH * scale), (int) Math.round(height * scale),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.scale(scale, scale);
        wrapper.printAll(g);
        g.dispose();
        return img;
    }

    private static void layoutAll(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container) {
                layoutAll((Container) child);
            }
        }
    }

    // ---------------------------------------------------------------- the config

    /** The plugin's config with every setting at its default (a proxy that runs the interface's default methods). */
    private static FlipAssistantConfig defaultConfig() {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.isDefault()) {
                return MethodHandles.privateLookupIn(method.getDeclaringClass(), MethodHandles.lookup())
                        .unreflectSpecial(method, method.getDeclaringClass())
                        .bindTo(proxy)
                        .invokeWithArguments(args == null ? new Object[0] : args);
            }
            return null;
        };
        return (FlipAssistantConfig) Proxy.newProxyInstance(FlipAssistantConfig.class.getClassLoader(),
                new Class<?>[] {FlipAssistantConfig.class}, handler);
    }
}
