package com.flipassistant.ui.livegraphs;

import com.flipassistant.alch.AlchFinder;
import com.flipassistant.alch.AlchStats;
import com.flipassistant.alch.AlchTracker;
import com.flipassistant.local.EngineAdapter;
import com.flipassistant.log.SuggestionLogger;
import com.flipassistant.model.FlipManager;
import com.flipassistant.model.FlipV2;
import com.flipassistant.model.ItemIdName;
import com.flipassistant.model.ItemPrice;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferManager;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.OsrsLoginManager;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionPreferencesManager;
import com.flipassistant.prices.PriceStore;
import com.flipassistant.ui.FuzzySearchScorer;
import com.flipassistant.ui.GraphMath;
import com.flipassistant.ui.PanelStyle;
import com.flipassistant.ui.SidePanelGraph;
import com.flipassistant.ui.UiScale;
import com.flipassistant.ui.graph.DataManager;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.ImageUtil;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.BorderFactory;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * The "Flip Assistant - Live graphs" window: four views (Cards, List, Watchlist, High alch) of live charts for the player's GE offers, the
 * current suggestion, recently flipped items and the items the player pinned (see {@link LiveGraphGroups}).
 *
 * <p>Opened by the graph button of the suggestion card. While it is open: each item fetches its series again when
 * the 60 s cache expires and appends the newest /latest point in between, the player's own trades are re-read
 * every 60 s and right after a fill, and the groups follow offers, the suggestion and flips. Every file read and
 * fetch runs off the Swing and client threads; the UI is only touched on the Swing thread. Closing the window
 * stops its timer and removes its listeners.
 */
@Slf4j
@Singleton
public class LiveGraphsWindow {

    /** Everything the window reads from the plugin. The live one is {@link #fromPlugin}; a test or a render gives its own. */
    public interface Sources {
        /** Fetches the series of an item; the callback may run on any thread. */
        void fetchGraph(int itemId, Consumer<ItemPrice> callback);

        PriceStore.Latest latest(int itemId);

        /** The item's name from /mapping, or null. */
        String nameOf(int itemId);

        /** Every item with a name, for the search box. */
        Collection<ItemIdName> allItems();

        Image icon(int itemId);

        /** The gp coin as a picture: the coin-stack sprite (the single-coin one is mostly transparent). */
        default Image coinIcon() {
            return icon(995);
        }

        /** The item's high alch value from /mapping, or null when unknown. */
        default Integer highAlch(int itemId) {
            return null;
        }

        /** The item's buy limit from /mapping, or null when unknown. */
        default Integer buyLimit(int itemId) {
            return null;
        }

        /** The account hash, or null when nobody is logged in. */
        Long accountHash();

        /** Flips from the last 3 hours (read off the Swing thread). */
        List<FlipV2> recentFlips(long nowSec);

        /** The suggestion log lines of the account (read off the Swing thread). */
        List<String> readLogLines(long accountHash);

        /** The last offer of each GE slot (index 0 to 7, entries may be null) and its item name. */
        Offer[] offerSnapshot();

        String[] offerNameSnapshot();

        /** Starts listening to slot offers; returns the call that stops it. */
        Runnable addOfferListener(OfferManager.SlotOfferListener listener);

        /** Starts listening to fills the logger writes; returns the call that stops it. */
        Runnable addFillListener(Runnable listener);

        /** The best items to buy and alch right now (read off the Swing thread). */
        List<AlchFinder.Row> alchRows(long nowSec);

        /** Every alch item with a price, losses included, for the High alch search box (read off the Swing thread). */
        default List<AlchFinder.Row> alchSearchRows(long nowSec) {
            return alchRows(nowSec);
        }

        /** The F2P-only setting or a free-to-play world: the High alch tab then lists F2P items only. */
        default boolean f2pOnly() {
            return false;
        }

        /** The account's alch numbers, session and all time (read off the Swing thread). */
        AlchStats.Snapshot alchStats(long accountHash);

        /** Changes whenever the alch numbers may have changed. */
        long alchVersion();

        /** Starts the alch session numbers again from zero. */
        void resetAlchSession();
    }

    static final long REFETCH_MS = 60_000L;
    /** Pixels of one scroll unit; a notch of the wheel scrolls three of them. */
    static final int SCROLL_UNIT = 48;
    private static final int TOP_FONT = 18;
    private static final int GROUP_FONT = 20;
    private static final int BUTTON_HEIGHT = 32;
    private static final long ALCH_FINDER_MS = 30_000L;
    private static final int TICK_MS = 5_000;
    private static final int TICKS_PER_MINUTE = 12;
    private static final int SEARCH_RESULTS = 8;
    private static final String TITLE = "Flip Assistant – Live graphs";

    private final Sources sources;
    private final PinnedGraphs pins;
    private final ScheduledExecutorService executor;
    private final FuzzySearchScorer scorer = new FuzzySearchScorer();
    private final AtomicLong sessionCounter = new AtomicLong();
    private final AtomicBoolean refreshPending = new AtomicBoolean();
    private final AtomicBoolean alchRefreshing = new AtomicBoolean();
    private volatile Suggestion suggestion;

    // Swing thread only
    private long session;
    private JFrame frame;
    private Timer timer;
    /** Once a second: only rewrites the "Updated Xs ago" label from the data timestamp. */
    private Timer ageTimer;
    private Runnable removeOfferListener = () -> { };
    private Runnable removeFillListener = () -> { };
    private final Offer[] offers = new Offer[8];
    private final String[] offerNames = new String[8];
    private List<Integer> recentItems = new ArrayList<>();
    private List<GraphMath.OwnFill> fills = new ArrayList<>();
    private final Map<Integer, SeriesHolder> cards = new LinkedHashMap<>();
    /** Each card's time range: its own choice, or the one "Set all" gave. Kept for the session. */
    private final CardRanges ranges = new CardRanges();
    /** Compact cards (half the height, price and offer lines only). Kept for the session. */
    private boolean compact;
    /** The UI scale of the whole window (Ctrl+wheel, Ctrl+0 resets). Kept for the session. */
    private double scale = UiScale.DEFAULT;
    private double wheelSteps;
    /** The pieces of the top bar and the window that set their fonts and borders again when the scale changes. */
    private final List<Runnable> restyle = new ArrayList<>();
    private JLabel zoomLabel;
    private Timer zoomLabelTimer;
    private Segmented setAllButtons;
    private Segmented viewButtons;
    private Segmented modeButtons;
    private Segmented.Btn compactBtn;
    private int tickCount;
    /** When a price series last loaded OK (ms); 0 until then. Swing thread. */
    private long lastDataMs;
    private JLabel updatedLabel;
    private boolean pinsLoading;
    /** An item the menu asked for while the pins were still loading; shown once they are. */
    private int pendingShowItem = -1;
    private ScrollBody body;
    private CardsView cardsView;
    private ListView listView;
    private WatchlistView watchlistView;
    private List<FlipV2> recentFlipList = new ArrayList<>();
    private List<OfferRows.Cancelled> cancelledRows = new ArrayList<>();
    private Map<Integer, Long> flipProfits = new java.util.HashMap<>();
    private final Map<Integer, List<Candles.Point>> pointCache = new java.util.HashMap<>();
    private final Map<Integer, Integer> pointSig = new java.util.HashMap<>();
    private AlchSection alchSection;
    /** The item whose card is open in the High alch tab, or -1. Its series is loaded like a pinned card's. */
    private int alchExpanded = -1;
    private long lastAlchVersion = -1;
    private Long lastAlchAccount;
    private long lastFinderMs;
    private JScrollPane scroll;
    private JTextField searchField;
    private JPopupMenu popup;
    private List<ItemIdName> results = new ArrayList<>();
    private int selectedResult;
    private List<ItemIdName> searchItems = new ArrayList<>();
    private long searchItemsAtMs;
    private final QueryGuard searchQueries = new QueryGuard();
    /** The High alch tab is locked on F2P (an F2P world or the F2P-only setting). Swing thread. */
    private boolean alchF2p;

    @Inject
    public LiveGraphsWindow(EngineAdapter engineAdapter, PriceStore priceStore, OfferManager offerManager,
                            FlipManager flipManager, SuggestionLogger suggestionLogger,
                            OsrsLoginManager osrsLoginManager, ScheduledExecutorService executor,
                            ItemManager itemManager, com.flipassistant.controller.Persistance persistance,
                            com.google.gson.Gson gson, AlchStats alchStats, SuggestionPreferencesManager preferences) {
        this(fromPlugin(engineAdapter, priceStore, offerManager, flipManager, suggestionLogger, osrsLoginManager,
                itemManager, alchStats, preferences), new PinnedGraphs(PinnedGraphs.fileStore(persistance, gson), gson), executor);
    }

    public LiveGraphsWindow(Sources sources, PinnedGraphs pins, ScheduledExecutorService executor) {
        this.sources = sources;
        this.pins = pins;
        this.executor = executor;
    }

    // ---------------------------------------------------------------- the plugin's sources

    private static Sources fromPlugin(EngineAdapter engineAdapter, PriceStore priceStore, OfferManager offerManager,
                                      FlipManager flipManager, SuggestionLogger suggestionLogger,
                                      OsrsLoginManager osrsLoginManager, ItemManager itemManager,
                                      AlchStats alchStats, SuggestionPreferencesManager preferences) {
        return new Sources() {
            @Override
            public void fetchGraph(int itemId, Consumer<ItemPrice> callback) {
                engineAdapter.fetchItemPriceWithGraph(itemId, callback);
            }

            @Override
            public PriceStore.Latest latest(int itemId) {
                return priceStore.getLatest(itemId);
            }

            @Override
            public String nameOf(int itemId) {
                PriceStore.ItemMapping m = priceStore.getMapping(itemId);
                return m == null ? null : m.name;
            }

            @Override
            public Integer buyLimit(int itemId) {
                PriceStore.ItemMapping m = priceStore.getMapping(itemId);
                return m == null ? null : m.limit;
            }

            @Override
            public Integer highAlch(int itemId) {
                PriceStore.ItemMapping m = priceStore.getMapping(itemId);
                return m == null || m.highalch <= 0 ? null : m.highalch;
            }

            @Override
            public Collection<ItemIdName> allItems() {
                List<ItemIdName> items = new ArrayList<>();
                for (PriceStore.ItemMapping m : priceStore.getAllMappings().values()) {
                    if (m.name != null) {
                        items.add(new ItemIdName(m.id, m.name));
                    }
                }
                return items;
            }

            @Override
            public Image icon(int itemId) {
                return itemManager.getImage(itemId);
            }

            @Override
            public Image coinIcon() {
                return itemManager.getImage(995, 10000, false);
            }

            @Override
            public Long accountHash() {
                return osrsLoginManager.getAccountHash();
            }

            @Override
            public List<FlipV2> recentFlips(long nowSec) {
                // all accounts, from just before the window, newest first: not tied to the Profit log's interval
                int from = (int) (nowSec - LiveGraphGroups.RECENT_WINDOW_SECONDS - 60);
                return flipManager.getPageFlips(1, 50, from, null);
            }

            @Override
            public List<String> readLogLines(long accountHash) {
                return suggestionLogger.readLogLines(accountHash);
            }

            @Override
            public Offer[] offerSnapshot() {
                return offerManager.snapshotSlotOffers();
            }

            @Override
            public String[] offerNameSnapshot() {
                return offerManager.snapshotSlotNames();
            }

            @Override
            public Runnable addOfferListener(OfferManager.SlotOfferListener listener) {
                offerManager.addSlotOfferListener(listener);
                return () -> offerManager.removeSlotOfferListener(listener);
            }

            @Override
            public Runnable addFillListener(Runnable listener) {
                suggestionLogger.addFillListener(listener);
                return () -> suggestionLogger.removeFillListener(listener);
            }

            @Override
            public List<AlchFinder.Row> alchRows(long nowSec) {
                return AlchFinder.find(priceStore, f2pOnly(), nowSec);
            }

            @Override
            public List<AlchFinder.Row> alchSearchRows(long nowSec) {
                return AlchFinder.findAll(priceStore, false, nowSec);
            }

            @Override
            public boolean f2pOnly() {
                // on a free-to-play world members items cannot be bought, so they are left out there too
                return preferences.isF2pOnlyMode() || osrsLoginManager.isOnF2pWorld();
            }

            @Override
            public AlchStats.Snapshot alchStats(long accountHash) {
                return alchStats.snapshot(accountHash);
            }

            @Override
            public long alchVersion() {
                return alchStats.version();
            }

            @Override
            public void resetAlchSession() {
                alchStats.resetSession();
            }
        };
    }

    // ---------------------------------------------------------------- opening and closing

    /** Shows the window (or brings it to the front). Any thread. */
    public void open() {
        SwingUtilities.invokeLater(() -> {
            openOnSwing();
            if (suggestion != null) {
                // after the layout pass, so the suggestion chart (the first one) is in view
                SwingUtilities.invokeLater(() -> {
                    if (scroll != null) {
                        scroll.getVerticalScrollBar().setValue(0);
                    }
                });
            }
        });
    }

    /**
     * Opens the window (or brings it forward) on the Watchlist with this item selected and its chart shown; the item
     * is pinned when it is not already. Used by the "Flip Assistant graph" menu entries. Any thread.
     */
    public void showItem(int itemId) {
        SwingUtilities.invokeLater(() -> {
            openOnSwing();
            showItemOnSwing(itemId);
        });
    }

    /** Swing thread. Waits for the account's pins to load first, so they do not replace the choice. */
    void showItemOnSwing(int itemId) {
        if (frame == null || itemId <= 0) {
            return;
        }
        if (pinsLoading) {
            pendingShowItem = itemId;
            return;
        }
        if (!pins.contains(itemId)) {
            pins.add(itemId);
        }
        changed(() -> pins.settings().setView(LiveGraphSettings.View.WATCHLIST));
        viewButtons.setSelected(LiveGraphSettings.View.WATCHLIST.ordinal());
        rebuild();
        applyView();
        watchlistView.showItem(itemId);
    }

    /** Closes the window and stops its timer and listeners. Any thread. */
    public void dispose() {
        SwingUtilities.invokeLater(() -> {
            if (frame != null) {
                frame.dispose();
            }
        });
    }

    /** The graph button's window is told the suggestion the card shows. Swing thread. */
    public void onSuggestion(Suggestion s) {
        suggestion = s != null && !s.isWaitSuggestion() && s.getItemId() > 0 ? s : null;
        if (frame != null) {
            rebuild();
        }
    }

    private void openOnSwing() {
        openOnSwing(true);
    }

    /** Package-private for a render: builds the frame and loads it, without showing it or starting the timer. */
    JFrame openForRender() {
        openOnSwing(false);
        return frame;
    }

    private void openOnSwing(boolean visible) {
        if (frame != null) {
            frame.setState(JFrame.NORMAL);
            frame.toFront();
            return;
        }
        session = sessionCounter.incrementAndGet();
        final long mySession = session;
        lastDataMs = 0;
        buildFrame();

        Offer[] snapshot = sources.offerSnapshot();
        String[] names = sources.offerNameSnapshot();
        for (int i = 0; i < offers.length; i++) {
            offers[i] = snapshot != null && i < snapshot.length ? snapshot[i] : null;
            offerNames[i] = names != null && i < names.length ? names[i] : null;
        }
        removeOfferListener = sources.addOfferListener((slot, offer, name) ->
                SwingUtilities.invokeLater(() -> onOffer(mySession, slot, offer, name)));
        removeFillListener = sources.addFillListener(() -> refreshSoon(mySession));

        if (visible) {
            timer = new Timer(TICK_MS, e -> tick());
            timer.start();
            ageTimer = new Timer(1_000, e -> updateFreshness());
            ageTimer.start();
            frame.setVisible(true);
        }

        rebuild();
        loadPins();
        reloadRecentFlips();
        refreshTrades();
        lastFinderMs = 0;
        lastAlchVersion = -1;
        refreshAlch(true);
    }

    private void closed() {
        if (timer != null) {
            timer.stop();
            timer = null;
        }
        if (ageTimer != null) {
            ageTimer.stop();
            ageTimer = null;
        }
        removeOfferListener.run();
        removeFillListener.run();
        removeOfferListener = () -> { };
        removeFillListener = () -> { };
        session = sessionCounter.incrementAndGet(); // late answers for the old window are dropped
        cards.clear();
        frame = null;
        alchSection = null;
        cardsView = null;
        listView = null;
        watchlistView = null;
        body = null;
        pendingShowItem = -1;
        pointCache.clear();
        pointSig.clear();
        popup = null;
    }

    // ---------------------------------------------------------------- the frame

    private void buildFrame() {
        frame = new JFrame(TITLE);
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        frame.setIconImage(ImageUtil.loadImageResource(LiveGraphsWindow.class, "/icon-small.png"));
        frame.setSize(1400, 850);
        frame.setMinimumSize(new Dimension(520, 420));
        frame.setLocationByPlatform(true);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                closed();
            }
        });
        frame.setContentPane(buildContent());
    }

    /** The whole content of the window: top bar and the scrolling views. Also what a render draws. */
    JPanel buildContent() {
        restyle.clear();
        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(ColorScheme.DARK_GRAY_COLOR);
        content.add(buildTopBar(), BorderLayout.NORTH);

        alchExpanded = -1;
        alchSection = new AlchSection(sources::icon, this::pinFromAlch, this::resetAlchSession, this::tileModel,
                this::onAlchExpanded, sources.coinIcon(), this::onAlchFilter);
        applyAlchFilter(sources.f2pOnly());
        body = new ScrollBody();
        cardsView = new CardsView(sources.coinIcon(), this::tileModel);
        listView = new ListView(sources.coinIcon(), this::tileModel);
        watchlistView = new WatchlistView(sources.coinIcon(), this::tileModel);
        cardsView.setPinControl(pinControl);
        listView.setPinControl(pinControl);
        watchlistView.setPinControl(pinControl);
        alchSection.setPinControl(pinControl);
        body.add(viewComponent(), BorderLayout.CENTER);
        body.setBackground(viewComponent() == cardsView || viewComponent() == listView ? LiveGraphsTheme.BG
                : ColorScheme.DARK_GRAY_COLOR);
        scroll = new JScrollPane(body, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(body.getBackground());
        body.setFillHeight(viewComponent() == cardsView || viewComponent() == listView);
        scroll.getVerticalScrollBar().setUnitIncrement(SCROLL_UNIT);
        // The window handles the wheel itself: a plain wheel scrolls the page (also over a chart, which passes it on),
        // Ctrl+wheel zooms the whole window. Shift+wheel over a plot is the chart's time zoom (it never gets here).
        scroll.setWheelScrollingEnabled(false);
        scroll.addMouseWheelListener(this::onWheel);
        content.add(scroll, BorderLayout.CENTER);

        // Ctrl+0 puts the window zoom back to 100%
        javax.swing.InputMap keys = content.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        javax.swing.ActionMap actions = content.getActionMap();
        AbstractAction resetZoom = new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                setScale(UiScale.DEFAULT, true);
            }
        };
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_0, InputEvent.CTRL_DOWN_MASK), "zoomReset");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_NUMPAD0, InputEvent.CTRL_DOWN_MASK), "zoomReset");
        actions.put("zoomReset", resetZoom);
        applyScale();
        return content;
    }

    /** Plain wheel scrolls the page; Ctrl+wheel zooms the window (one step of 10% per notch). */
    private void onWheel(MouseWheelEvent e) {
        if (e.isControlDown()) {
            wheelSteps += -e.getPreciseWheelRotation();
            int whole = (int) wheelSteps; // truncates toward zero
            if (whole != 0) {
                wheelSteps -= whole;
                setScale(UiScale.step(scale, whole), true);
            }
            e.consume();
            return;
        }
        JScrollBar bar = scroll.getVerticalScrollBar();
        JScrollPane inner = innerScrollAt(e);
        if (inner != null) {
            bar = inner.getVerticalScrollBar();
        }
        int amount = Math.max(1, e.getScrollAmount());
        int delta = (int) Math.round(e.getPreciseWheelRotation() * amount * SCROLL_UNIT);
        bar.setValue(bar.getValue() + delta);
        e.consume();
    }

    /** The Cards / List / drawer pane under the pointer (the wheel scrolls that one, not the page), or null. */
    private JScrollPane innerScrollAt(MouseWheelEvent e) {
        java.awt.Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), scroll);
        java.awt.Component c = SwingUtilities.getDeepestComponentAt(scroll, p.x, p.y);
        while (c != null && c != scroll) {
            if (c instanceof JScrollPane && ((JScrollPane) c).getClientProperty(TrackWidthPanel.SCROLL_KEY) != null) {
                return (JScrollPane) c;
            }
            c = c.getParent();
        }
        return null;
    }

    /** Changes the UI scale of the whole window and, when asked, shows "Zoom 120%" in the top bar for a moment. */
    private void setScale(double newScale, boolean announce) {
        double next = UiScale.clamp(newScale);
        if (next != scale) {
            scale = next;
            applyScale();
        }
        if (announce && zoomLabel != null) {
            zoomLabel.setText(UiScale.label(scale));
            if (zoomLabelTimer == null) {
                zoomLabelTimer = new Timer(1500, e -> zoomLabel.setText(" "));
                zoomLabelTimer.setRepeats(false);
            }
            zoomLabelTimer.restart();
        }
    }

    /** Works every font and distance out again from the scale: top bar, High alch section, views. */
    private void applyScale() {
        for (Runnable r : restyle) {
            r.run();
        }
        if (alchSection != null) {
            alchSection.setScale(scale);
        }
        if (cardsView != null) {
            cardsView.setScale(scale);
        }
        if (listView != null) {
            listView.setScale(scale);
        }
        if (watchlistView != null) {
            watchlistView.setScale(scale);
        }
        if (frame != null) {
            rebuild();
        }
    }

    private JPanel buildTopBar() {
        JPanel bar = new JPanel(new WrapLayout(FlowLayout.LEFT, 6, 6));
        bar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        padded(bar, 4, 10, 4, 10);

        JPanel titleBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        titleBox.setOpaque(false);
        titleBox.add(new LiveGraphsTheme.Coin(sources.coinIcon(), 18));
        JLabel title = new JLabel("Live graphs");
        title.setForeground(LiveGraphsTheme.TITLE);
        title.setFont(font(true, TOP_FONT + 2));
        restyle.add(() -> title.setFont(font(true, TOP_FONT + 2)));
        titleBox.add(title);
        bar.add(titleBox);

        JLabel updated = new JLabel(LiveFmt.updatedAgo(System.currentTimeMillis(), lastDataMs));
        updated.setForeground(LiveGraphsTheme.MUTED);
        updated.setFont(font(false, TOP_FONT));
        restyle.add(() -> updated.setFont(font(false, TOP_FONT)));
        updatedLabel = updated;
        bar.add(updated);

        Segmented.Btn reload = new Segmented.Btn("↻", TOP_FONT, BUTTON_HEIGHT);
        reload.setToolTipText("Reload all price history now");
        reload.onClick(this::reloadAll);
        restyle.add(() -> reload.setScale(scale));
        bar.add(reload);

        JPanel searchBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchBox.setOpaque(false);
        JLabel searchLabel = label("Pin an item");
        searchField = new JTextField(16);
        searchField.setBackground(ColorScheme.DARK_GRAY_COLOR);
        searchField.setForeground(Color.WHITE);
        searchField.setCaretColor(Color.WHITE);
        restyle.add(() -> {
            searchField.setFont(font(false, TOP_FONT));
            searchField.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(PanelStyle.CHIP_BORDER, 1),
                    BorderFactory.createEmptyBorder(UiScale.px(7, scale), UiScale.px(8, scale),
                            UiScale.px(7, scale), UiScale.px(8, scale))));
        });
        searchField.setToolTipText("Type an item name, Enter or a click pins it");
        if (popup == null) { // one popup per window: the rows are replaced in it, never a second popup
            popup = new JPopupMenu();
            popup.setFocusable(false);
        }
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updateResults();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updateResults();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updateResults();
            }
        });
        searchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                onSearchKey(e);
            }
        });
        searchBox.add(searchLabel);
        searchBox.add(searchField);
        bar.add(searchBox);

        zoomLabel = label(" ");
        zoomLabel.setForeground(ColorScheme.BRAND_ORANGE);
        // no reserved width: an empty label takes no room, so the bar fits on one row at a typical width
        bar.add(zoomLabel);

        LiveGraphSettings st = pins.settings();
        viewButtons = segmentedOf(LiveGraphSettings.View.values(), st.getView().ordinal(),
                i -> {
                    changed(() -> pins.settings().setView(LiveGraphSettings.View.values()[i]));
                    applyView();
                });
        bar.add(viewButtons);
        modeButtons = segmentedOf(LiveGraphSettings.ChartMode.values(), st.getChartMode().ordinal(),
                i -> {
                    changed(() -> pins.settings().setChartMode(LiveGraphSettings.ChartMode.values()[i]));
                    refreshCardsView(); // push the new look to every chart now, not at the next data tick
                });
        bar.add(modeButtons);
        String[] rangeLabels = new String[SidePanelGraph.Range.values().length];
        for (SidePanelGraph.Range r : SidePanelGraph.Range.values()) {
            rangeLabels[r.ordinal()] = r.label;
        }
        setAllButtons = new Segmented(rangeLabels, ranges.getAll().ordinal(), TOP_FONT, BUTTON_HEIGHT,
                i -> changed(() -> {
                    pins.settings().setRange(SidePanelGraph.Range.values()[i]);
                    setAllRanges(SidePanelGraph.Range.values()[i]);
                }));
        restyle.add(() -> setAllButtons.setScale(scale));
        bar.add(setAllButtons);

        Segmented.Btn compactButton = new Segmented.Btn("Compact", TOP_FONT, BUTTON_HEIGHT);
        compactButton.setOn(compact);
        compactButton.setToolTipText("Smaller charts and tighter rows, for skimming many items");
        compactButton.onClick(() -> {
            changed(() -> {
                compact = !compact;
                pins.settings().setCompact(compact);
            });
            compactButton.setOn(compact);
            applyCompact();
        });
        compactBtn = compactButton;
        restyle.add(() -> compactButton.setScale(scale));
        bar.add(compactButton);

        Segmented.Btn customize = new Segmented.Btn("Customize ▾", TOP_FONT, BUTTON_HEIGHT);
        customize.onClick(() -> {
            JPopupMenu menu = new JPopupMenu();
            menu.setBorder(BorderFactory.createEmptyBorder());
            menu.add(new CustomizePanel(pins.settings(), () -> {
                changed(() -> { });
                rebuild();
            }, font(false, TOP_FONT),
                    font(true, TOP_FONT)));
            menu.show(customize, 0, customize.getHeight());
        });
        restyle.add(() -> customize.setScale(scale));
        bar.add(customize);

        return bar;
    }

    private <E extends Enum<E>> Segmented segmentedOf(E[] values, int selected, java.util.function.IntConsumer onSelect) {
        String[] texts = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            texts[i] = values[i] instanceof LiveGraphSettings.View ? ((LiveGraphSettings.View) values[i]).label
                    : ((LiveGraphSettings.ChartMode) values[i]).label;
        }
        Segmented seg = new Segmented(texts, selected, TOP_FONT, BUTTON_HEIGHT, onSelect);
        restyle.add(() -> seg.setScale(scale));
        return seg;
    }

    /** Applies one edit of the look settings and saves them for the account (off the Swing thread). */
    private void changed(Runnable edit) {
        edit.run();
        if (!pinsLoading) {
            executor.submit(pins::save);
        }
    }

    /** The component of the chosen view. */
    private java.awt.Component viewComponent() {
        switch (pins.settings().getView()) {
            case CARDS:
                return cardsView;
            case LIST:
                return listView;
            case WATCHLIST:
                return watchlistView;
            case ALCH:
                return alchSection;
            default:
                return cardsView;
        }
    }

    private void applyView() {
        if (body == null || cardsView == null || listView == null || watchlistView == null || alchSection == null) {
            return;
        }
        java.awt.Component want = viewComponent();
        for (java.awt.Component c : new java.awt.Component[] {cardsView, listView, watchlistView, alchSection}) {
            if (c != want && c.getParent() == body) {
                body.remove(c);
            }
        }
        if (want.getParent() != body) {
            body.add(want, BorderLayout.CENTER);
        }
        // the page behind the view: the dark brown of the Cards / List views, so a short list leaves no grey below it
        java.awt.Color page = want == cardsView || want == listView ? LiveGraphsTheme.BG : ColorScheme.DARK_GRAY_COLOR;
        body.setBackground(page);
        body.setFillHeight(want == cardsView || want == listView);
        scroll.getViewport().setBackground(page);
        body.revalidate();
        body.repaint();
        refreshCardsView();
        if (alchShowing()) {
            lastFinderMs = 0; // the finder list is read now, or on the next tick when a read is already running
            refreshAlch(true);
        }
    }

    /** True while the High alch tab is the chosen view. */
    private boolean alchShowing() {
        return frame != null && alchSection != null && pins.settings().getView() == LiveGraphSettings.View.ALCH;
    }

    /** Pulls the data again in the view that is showing (the other one is rebuilt when it is switched to). */
    private void refreshViews() {
        if (cardsView != null && cardsView.getParent() == body) {
            cardsView.refresh();
        }
        if (listView != null && listView.getParent() == body) {
            listView.refresh();
        }
        if (watchlistView != null && watchlistView.getParent() == body) {
            watchlistView.refresh();
        }
        if (alchSection != null && alchSection.getParent() == body) {
            alchSection.refreshCard();
        }
    }

    /** Hands the offers panel of the Watchlist its three lists. */
    private void refreshOffersPanel() {
        if (watchlistView == null) {
            return;
        }
        watchlistView.setOffers(OfferRows.active(offers, offerNames),
                OfferRows.completed(recentFlipList, this::nameOf), cancelledRows);
    }

    private void applyCompact() {
        if (cardsView != null) {
            cardsView.setCompact(compact);
        }
        if (listView != null) {
            listView.setCompact(compact);
        }
    }

    /** Shows the loaded settings in the top bar and on the cards (the account's settings arrive after the window opens). */
    private void syncFromSettings() {
        LiveGraphSettings st = pins.settings();
        if (viewButtons != null) {
            viewButtons.setSelected(st.getView().ordinal());
            modeButtons.setSelected(st.getChartMode().ordinal());
            setAllButtons.setSelected(st.getRange().ordinal());
            compactBtn.setOn(st.isCompact());
        }
        compact = st.isCompact();
        if (alchSection != null) {
            applyAlchFilter(sources.f2pOnly());
        }
        applyView();
        ranges.setAll(st.getRange());
        applyCompact();
    }

    private JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(PanelStyle.TEXT);
        l.setFont(font(false, TOP_FONT));
        restyle.add(() -> l.setFont(font(false, TOP_FONT)));
        return l;
    }

    private Font font(boolean bold, int basePx) {
        return UiScale.font(bold, basePx, scale);
    }

    private void padded(JComponent c, int top, int left, int bottom, int right) {
        Runnable r = () -> c.setBorder(BorderFactory.createEmptyBorder(UiScale.px(top, scale), UiScale.px(left, scale),
                UiScale.px(bottom, scale), UiScale.px(right, scale)));
        r.run();
        restyle.add(r);
    }

    /** "Set all": every card gets this range, and the cards' own choices are dropped. */
    private void setAllRanges(SidePanelGraph.Range newRange) {
        ranges.setAll(newRange);
        refreshViews(); // the charts follow the click now, not at the next 5 s tick
    }

    // ---------------------------------------------------------------- the groups and the cards

    private List<Integer> offerItemIds() {
        List<Integer> ids = new ArrayList<>();
        for (Offer o : offers) {
            if (o != null && o.getStatus() != null && o.getStatus() != OfferStatus.EMPTY && o.getItemId() > 0) {
                ids.add(o.getItemId());
            }
        }
        return ids;
    }

    private Offer offerFor(int itemId) {
        for (Offer o : offers) {
            if (o != null && o.getStatus() != null && o.getStatus() != OfferStatus.EMPTY && o.getItemId() == itemId) {
                return o;
            }
        }
        return null;
    }

    /** Works out the groups again; adds, removes and re-orders the cards when they changed; updates every card's marks. */
    private void rebuild() {
        if (frame == null) {
            return;
        }
        Suggestion s = suggestion;
        List<LiveGraphGroups.Section> sections = LiveGraphGroups.build(pins.items(), offerItemIds(),
                s == null ? -1 : s.getItemId(), recentItems);

        List<Integer> wanted = new ArrayList<>();
        for (LiveGraphGroups.Section section : sections) {
            wanted.addAll(section.itemIds);
        }
        if (alchExpanded > 0 && !wanted.contains(alchExpanded)) {
            wanted.add(alchExpanded); // the open High alch row needs its series too
        }
        cards.keySet().removeIf(id -> !wanted.contains(id));
        for (Integer id : wanted) {
            if (!cards.containsKey(id)) {
                SeriesHolder card = new SeriesHolder(id, nameOf(id));
                cards.put(id, card);
                fetch(card);
            }
        }
        if (cardsView != null) {
            LiveGraphSettings st = pins.settings();
            Map<LiveGraphSettings.Column, List<Integer>> byColumn = CardColumns.assign(sections, st);
            List<String> labels = new ArrayList<>();
            List<List<Integer>> ids = new ArrayList<>();
            for (LiveGraphSettings.Column c : st.visibleColumns()) {
                labels.add(c.label);
                ids.add(byColumn.get(c));
            }
            cardsView.setColumns(labels, ids);
            listView.setColumns(labels, ids);
            if (alchSection != null) {
                alchSection.setMine(labels, ids);
            }
            if (s != null && st.isSuggestionFirst()) {
                watchlistView.setPreferred(s.getItemId());
            }
            watchlistView.setColumns(labels, ids);
            refreshOffersPanel();
            refreshCardsView();
        }
    }

    /** Hands the chart look settings to the Cards view, which pulls every tile and the open drawer again. */
    private void refreshCardsView() {
        if (cardsView == null || listView == null || watchlistView == null) {
            return;
        }
        LiveGraphSettings st = pins.settings();
        LiveChart.Style style = st.getChartMode() == LiveGraphSettings.ChartMode.CANDLES ? LiveChart.Style.CANDLES
                : LiveChart.Style.LINE;
        cardsView.setLook(style, st.isVolumeBars(), st.isOfferLine());
        listView.setLook(style, st.isVolumeBars(), st.isOfferLine());
        watchlistView.setLook(style, st.isVolumeBars(), st.isOfferLine());
        if (alchSection != null) {
            alchSection.setLook(style, st.isVolumeBars(), st.isOfferLine());
        }
    }

    /** What the Cards view shows for an item: null while the item has no card. */
    private TileModel tileModel(int itemId) {
        SeriesHolder card = cards.get(itemId);
        if (card == null) {
            return null;
        }
        TileModel m = new TileModel();
        m.itemId = itemId;
        m.name = card.getName();
        m.icon = sources.icon(itemId);
        m.pinned = pins.contains(itemId);
        m.range = ranges.get(itemId);
        m.points = pointsOf(card);
        m.loading = card.loading && m.points.isEmpty();
        Suggestion s = suggestion;
        boolean isSuggestion = s != null && s.getItemId() == itemId;
        Offer offer = offerFor(itemId);
        m.status = TileText.status(offer == null ? null : offer.getStatus(), isSuggestion, pins.contains(itemId),
                recentItems.contains(itemId));
        Long margin = null;
        PriceStore.Latest latest = sources.latest(itemId);
        if (latest != null) {
            m.high = latest.high == null ? null : latest.high.longValue();
            m.low = latest.low == null ? null : latest.low.longValue();
            margin = QuoteData.marginAfterTax(m.high, m.low, itemId);
        }
        Integer limit = sources.buyLimit(itemId);
        m.limit = limit == null ? null : limit.longValue();
        PriceStore.Latest nature = sources.latest(AlchTracker.NATURE_RUNE_ID);
        Long alch = AlchNote.profitEach(sources.highAlch(itemId), m.low,
                nature == null || nature.low == null ? null : nature.low.longValue());
        m.alchEach = AlchNote.beatsFlip(alch, margin) ? alch : null;
        QuotePanel.OfferInfo info = null;
        if (offer != null) {
            boolean buy = offer.getStatus() == OfferStatus.BUY;
            m.offerSide = buy ? "BUY" : "SELL";
            m.offerPrice = offer.getPrice();
            m.offerQuantity = offer.getAmountTotal();
            m.offerFilled = offer.getAmountTraded();
            m.offerRemaining = Math.max(0, offer.getAmountTotal() - offer.getAmountTraded());
            m.statusLine = TileText.offerLine(buy, offer.getAmountTotal(), offer.getPrice(), offer.getAmountTraded());
            info = new QuotePanel.OfferInfo(buy ? "Your buy offer" : "Your sell offer", offer.getPrice(),
                    offer.getAmountTraded(), offer.getAmountTotal(),
                    QuoteData.expectedProfit(QuoteData.offerMargin(buy, m.high, m.low, offer.getPrice(), itemId),
                            offer.getAmountTotal()), buy);
        } else if (isSuggestion) {
            boolean buy = s.isBuySuggestion();
            m.suggestedPrice = s.getPrice();
            m.statusLine = TileText.suggestionLine(buy, s.getQuantity(), s.getPrice(), s.getExpectedProfit());
            info = new QuotePanel.OfferInfo(buy ? "Suggested buy" : "Suggested sell", s.getPrice(), 0, s.getQuantity(),
                    s.getExpectedProfit() == null ? null : Math.round(s.getExpectedProfit()), buy);
        } else if (flipProfits.containsKey(itemId)) {
            m.statusLine = TileText.flipLine(flipProfits.get(itemId));
        } else if (pins.contains(itemId)) {
            m.statusLine = "Pinned";
        }
        m.offerInfo = info;
        return m;
    }

    /** The candle points of a card's series, made again only when the series changed. */
    private List<Candles.Point> pointsOf(SeriesHolder card) {
        DataManager dm = card.data();
        if (dm == null) {
            return java.util.Collections.emptyList();
        }
        int id = card.getItemId();
        int sig = dm.highDatapoints.size() * 31 + dm.lowDatapoints.size();
        if (!dm.highDatapoints.isEmpty()) {
            sig = sig * 31 + dm.highDatapoints.get(dm.highDatapoints.size() - 1).time;
        }
        if (!dm.lowDatapoints.isEmpty()) {
            sig = sig * 31 + dm.lowDatapoints.get(dm.lowDatapoints.size() - 1).time;
        }
        List<Candles.Point> cached = pointCache.get(id);
        if (cached == null || pointSig.get(id) != sig) {
            cached = SeriesPoints.of(dm);
            pointCache.put(id, cached);
            pointSig.put(id, sig);
        }
        return cached;
    }

    private String nameOf(int itemId) {
        String name = sources.nameOf(itemId);
        if (name != null) {
            return name;
        }
        for (int i = 0; i < offers.length; i++) {
            if (offers[i] != null && offers[i].getItemId() == itemId && offerNames[i] != null) {
                return offerNames[i];
            }
        }
        Suggestion s = suggestion;
        if (s != null && s.getItemId() == itemId && s.getName() != null) {
            return s.getName();
        }
        return "Item " + itemId;
    }

    // ---------------------------------------------------------------- fetching and live updates

    private void fetch(SeriesHolder card) {
        if (card.loading) {
            return;
        }
        card.loading = true;
        final long mySession = session;
        final int itemId = card.getItemId();
        try {
            // the answer arrives on an OkHttp thread; the UI is only touched after the hop to the Swing thread
            sources.fetchGraph(itemId, price -> SwingUtilities.invokeLater(() -> onFetched(mySession, card, price)));
        } catch (RuntimeException e) {
            log.warn("could not start the graph fetch for item {}", itemId, e);
            card.loading = false;
            card.fetchedAtMs = System.currentTimeMillis();
        }
    }

    /** The reload button: refetches every card that is not already loading, then the trades. Swing thread. */
    private void reloadAll() {
        boolean any = false;
        for (SeriesHolder card : new ArrayList<>(cards.values())) {
            if (!card.loading) {
                any = true;
                fetch(card);
            }
        }
        if (!any) {
            return;
        }
        refreshTrades();
        reloadRecentFlips();
        updateFreshness();
    }

    /** Shows how old the newest price data is; red when it is 3 minutes or more. Swing thread. */
    private void updateFreshness() {
        if (updatedLabel == null) {
            return;
        }
        long now = System.currentTimeMillis();
        updatedLabel.setText(LiveFmt.updatedAgo(now, lastDataMs));
        updatedLabel.setForeground(LiveFmt.isStale(now, lastDataMs) ? LiveGraphsTheme.DOWN : LiveGraphsTheme.MUTED);
    }

    private void onFetched(long fromSession, SeriesHolder card, ItemPrice price) {
        if (fromSession != session || frame == null || cards.get(card.getItemId()) != card) {
            return;
        }
        card.loading = false;
        card.fetchedAtMs = System.currentTimeMillis(); // a failed fetch is tried again after 60 s too
        try {
            String error = price == null ? "" : price.getMessage();
            if (price == null || price.getGraphData() == null || (error != null && !error.isEmpty())) {
                return;
            }
            DataManager dm = new DataManager(price.getGraphData());
            card.setData(price.getGraphData().name, dm);
            lastDataMs = System.currentTimeMillis();
            card.tick(sources.latest(card.getItemId()));
            refreshViews();
            updateFreshness();
        } catch (RuntimeException e) {
            log.warn("could not read the price series for item {}", card.getItemId(), e);
        }
    }

    private void tick() {
        if (frame == null) {
            return;
        }
        tickCount++;
        long now = System.currentTimeMillis();
        for (SeriesHolder card : new ArrayList<>(cards.values())) {
            card.tick(sources.latest(card.getItemId()));
            if (!card.loading && now - card.fetchedAtMs >= REFETCH_MS) {
                fetch(card);
            }
        }
        refreshViews();
        if (tickCount % TICKS_PER_MINUTE == 0) {
            refreshTrades();
            reloadRecentFlips();
        }
        if (!pinsLoading && !Objects.equals(sources.accountHash(), pins.getAccountHash())) {
            loadPins();
            refreshTrades();
        }
        if (alchSection != null) {
            boolean finderDue = alchShowing() && now - lastFinderMs >= ALCH_FINDER_MS;
            boolean statsDue = sources.alchVersion() != lastAlchVersion
                    || !Objects.equals(sources.accountHash(), lastAlchAccount);
            if (finderDue || statsDue) {
                refreshAlch(finderDue);
            }
        }
        updateFreshness();
    }

    // ---------------------------------------------------------------- the High alch section

    /** Reads the alch numbers (and the finder's list) off the Swing thread, then shows them. Swing thread. */
    private void refreshAlch(boolean withFinder) {
        if (alchSection == null || !alchRefreshing.compareAndSet(false, true)) {
            return;
        }
        final long mySession = session;
        final Long hash = sources.accountHash();
        final boolean finder = withFinder && alchShowing();
        if (finder) {
            lastFinderMs = System.currentTimeMillis();
        }
        executor.submit(() -> {
            try {
                long version = sources.alchVersion();
                AlchStats.Snapshot snapshot = hash == null || !com.flipassistant.local.LocalTradeTracker.isUsableAccount(hash) ? null : sources.alchStats(hash);
                // the whole priced list is built here, off the Swing thread; the filters run on it in memory
                List<AlchFinder.Row> pool = finder ? sources.alchSearchRows(Instant.now().getEpochSecond()) : null;
                boolean f2p = sources.f2pOnly();
                SwingUtilities.invokeLater(() -> {
                    if (mySession == session && frame != null && alchSection != null) {
                        if (f2p != alchF2p) {
                            applyAlchFilter(f2p); // a world hop or the F2P-only setting changed while the window is open
                        }
                        lastAlchVersion = version;
                        lastAlchAccount = hash;
                        alchSection.setStats(snapshot);
                        if (pool != null) {
                            alchSection.setPool(pool);
                        }
                    }
                });
            } catch (RuntimeException e) {
                log.warn("could not read the high alch numbers", e);
            } finally {
                alchRefreshing.set(false);
            }
        });
    }

    private void resetAlchSession() {
        sources.resetAlchSession();
        refreshAlch(false);
    }

    /** A click on a row of the finder's table: pins that item; the High alch tab stays showing. */
    /** The High alch tab opened or closed a row's card: makes sure the item has a series (fetched off the Swing thread). */
    private void onAlchExpanded(int itemId) {
        alchExpanded = itemId;
        rebuild();
    }

    /** Shows the saved High alch filters, with the scope locked on F2P while the player is F2P. Swing thread. */
    private void applyAlchFilter(boolean f2p) {
        alchF2p = f2p;
        alchSection.setScopeLocked(f2p);
        alchSection.setFilter(alchOptions(f2p));
    }

    /** The High alch filters from the account's settings; the scope is F2P while the player is F2P. */
    private com.flipassistant.alch.AlchFilter.Options alchOptions(boolean f2p) {
        LiveGraphSettings st = pins.settings();
        com.flipassistant.alch.AlchFilter.Scope scope = com.flipassistant.alch.AlchFilter.scopeFor(st.getAlchScope(), f2p);
        return new com.flipassistant.alch.AlchFilter.Options(scope, st.getAlchMinProfit(), st.getAlchMinVolume(),
                st.isAlchShowStale());
    }

    /** The player changed a High alch filter: remembers it for the account. */
    private void onAlchFilter(com.flipassistant.alch.AlchFilter.Options o) {
        boolean keepSavedScope = alchF2p; // the F2P lock is not the player's choice: the saved scope stays
        changed(() -> {
            LiveGraphSettings st = pins.settings();
            if (!keepSavedScope) {
                st.setAlchScope(o.scope);
            }
            st.setAlchMinProfit(o.minProfit);
            st.setAlchMinVolume(o.minVolume);
            st.setAlchShowStale(o.showStale);
        });
    }

    private void pinFromAlch(int itemId) {
        if (pinsLoading || body == null) {
            return;
        }
        pins.add(itemId);
        executor.submit(pins::save);
        rebuild();
    }

    private void onOffer(long fromSession, int slot, Offer offer, String name) {
        if (fromSession != session || frame == null || slot < 0 || slot >= offers.length) {
            return;
        }
        offers[slot] = offer;
        offerNames[slot] = name;
        rebuild();
        refreshSoon(fromSession);
    }

    /** Re-reads the trades and the flips in a moment (once for a burst of events). Any thread. */
    private void refreshSoon(long fromSession) {
        if (!refreshPending.compareAndSet(false, true)) {
            return;
        }
        executor.schedule(() -> {
            refreshPending.set(false);
            SwingUtilities.invokeLater(() -> {
                if (fromSession == session && frame != null) {
                    refreshTrades();
                    reloadRecentFlips();
                }
            });
        }, 2, TimeUnit.SECONDS);
    }

    private void loadPins() {
        final Long hash = sources.accountHash();
        final long mySession = session;
        pinsLoading = true;
        executor.submit(() -> {
            try {
                pins.switchAccount(hash);
            } catch (RuntimeException e) {
                log.warn("could not load the pinned graphs", e);
            }
            SwingUtilities.invokeLater(() -> {
                pinsLoading = false;
                if (mySession == session && frame != null) {
                    syncFromSettings();
                    rebuild();
                    if (pendingShowItem > 0) {
                        int item = pendingShowItem;
                        pendingShowItem = -1;
                        showItemOnSwing(item);
                    }
                }
            });
        });
    }

    private void reloadRecentFlips() {
        final long mySession = session;
        executor.submit(() -> {
            try {
                long now = Instant.now().getEpochSecond();
                List<FlipV2> flips = sources.recentFlips(now);
                List<Integer> items = LiveGraphGroups.recentItems(flips, now);
                Map<Integer, Long> profits = TileText.lastProfits(flips);
                SwingUtilities.invokeLater(() -> {
                    if (mySession == session && frame != null) {
                        recentFlipList = flips;
                        refreshOffersPanel();
                    }
                    if (mySession == session && frame != null && !items.equals(recentItems)) {
                        recentItems = items;
                        flipProfits = profits;
                        rebuild();
                    } else if (mySession == session && frame != null) {
                        flipProfits = profits;
                    }
                });
            } catch (RuntimeException e) {
                log.warn("could not read the recent flips for the live graphs", e);
            }
        });
    }

    private void refreshTrades() {
        final Long hash = sources.accountHash();
        if (hash == null || !com.flipassistant.local.LocalTradeTracker.isUsableAccount(hash)) {
            return;
        }
        final long mySession = session;
        executor.submit(() -> {
            try {
                List<String> lines = sources.readLogLines(hash);
                List<GraphMath.OwnFill> parsed = GraphMath.parseFills(lines);
                List<OfferRows.Cancelled> cancelled = OfferRows.cancelled(lines, this::nameOf);
                SwingUtilities.invokeLater(() -> {
                    if (mySession == session && frame != null) {
                        cancelledRows = cancelled;
                        if (watchlistView != null) {
                            watchlistView.setCancelled(cancelled);
                        }
                        fills = parsed;
                    }
                });
            } catch (RuntimeException e) {
                log.warn("could not read the suggestion log for the live graphs", e);
            }
        });
    }

    // ---------------------------------------------------------------- the search box

    /**
     * Ranks the items for the text, off the Swing thread, and shows the answer if it is still the newest one. Called
     * on every change of the text (an insert, a removal such as Backspace, or any other change). Swing thread.
     */
    private void updateResults() {
        if (popup == null || searchField == null) {
            return;
        }
        final long tag = searchQueries.next(); // every older query is stale from here on
        final String text = searchField.getText();
        if (text.trim().isEmpty()) {
            results = new ArrayList<>();
            selectedResult = 0;
            hideResults();
            return;
        }
        final long now = System.currentTimeMillis();
        final boolean reload = searchItems.isEmpty() || now - searchItemsAtMs > 5 * 60_000L;
        final List<ItemIdName> cached = searchItems;
        final long mySession = session;
        executor.submit(() -> {
            try {
                List<ItemIdName> items = reload ? new ArrayList<>(sources.allItems()) : cached;
                List<ItemIdName> ranked = ItemSearch.rank(text, items, SEARCH_RESULTS, scorer);
                SwingUtilities.invokeLater(() -> {
                    if (mySession != session || frame == null || popup == null || !searchQueries.isLatest(tag)) {
                        return; // the window closed, or a newer query is on its way
                    }
                    if (reload) {
                        searchItems = items;
                        searchItemsAtMs = now;
                    }
                    results = ranked;
                    selectedResult = 0;
                    showResults();
                });
            } catch (RuntimeException e) {
                log.warn("could not rank the search results", e);
            }
        });
    }

    /** Empties the suggestion list and hides the popup, then repaints what was under it. */
    private void hideResults() {
        popup.setVisible(false);
        popup.removeAll();
        popup.revalidate();
        popup.repaint();
    }

    private void showResults() {
        popup.removeAll(); // the old rows go before the new ones come
        if (results.isEmpty() || searchField.getText().trim().isEmpty()) {
            hideResults();
            return;
        }
        for (int i = 0; i < results.size(); i++) {
            final int index = i;
            ItemIdName item = results.get(i);
            JLabel row = new JLabel(item.getName() + (pins.contains(item.getItemId()) ? "  (pinned)" : ""));
            row.setOpaque(true);
            row.setFont(font(false, TOP_FONT));
            row.setForeground(Color.WHITE);
            row.setBackground(i == selectedResult ? PanelStyle.BUTTON_BACKGROUND : ColorScheme.DARKER_GRAY_COLOR);
            row.setBorder(BorderFactory.createEmptyBorder(UiScale.px(4, scale), UiScale.px(8, scale), UiScale.px(4, scale), UiScale.px(8, scale)));
            row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            row.setPreferredSize(new Dimension(Math.max(UiScale.px(260, scale), searchField.getWidth()), UiScale.px(32, scale)));
            row.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    pinFromSearch(index);
                }
            });
            popup.add(row);
        }
        popup.pack(); // size to the new rows (a shorter list must not leave the old rows showing)
        popup.revalidate();
        popup.repaint();
        if (!popup.isVisible() && searchField.isShowing()) {
            popup.show(searchField, 0, searchField.getHeight());
            searchField.requestFocusInWindow();
        }
    }

    private void onSearchKey(KeyEvent e) {
        switch (e.getKeyCode()) {
            case KeyEvent.VK_DOWN:
                if (!results.isEmpty()) {
                    selectedResult = (selectedResult + 1) % results.size();
                    showResults();
                }
                e.consume();
                break;
            case KeyEvent.VK_UP:
                if (!results.isEmpty()) {
                    selectedResult = (selectedResult - 1 + results.size()) % results.size();
                    showResults();
                }
                e.consume();
                break;
            case KeyEvent.VK_ENTER:
                pinFromSearch(selectedResult);
                e.consume();
                break;
            case KeyEvent.VK_ESCAPE:
                popup.setVisible(false);
                e.consume();
                break;
            default:
                break;
        }
    }

    /** What the views' Pin / Unpin menus and pin icons use: the same store the "Pin an item" search writes to. */
    private final PinControl pinControl = new PinControl() {
        @Override
        public boolean isPinned(int itemId) {
            return pins.contains(itemId);
        }

        @Override
        public void setPinned(int itemId, boolean pinned) {
            if (pinsLoading || body == null) {
                return;
            }
            if (pinned) {
                pins.add(itemId);
            } else {
                pins.remove(itemId);
            }
            executor.submit(pins::save);
            rebuild();
        }
    };

    private void pinFromSearch(int index) {
        if (index < 0 || index >= results.size() || pinsLoading) {
            return;
        }
        int itemId = results.get(index).getItemId();
        popup.setVisible(false);
        searchField.setText("");
        pins.add(itemId);
        executor.submit(pins::save);
        rebuild();
        scroll.getVerticalScrollBar().setValue(0);
    }

    // ---------------------------------------------------------------- small pieces

    /** What the window scrolls: the chosen view (or the High alch page), as wide as the viewport. */
    private static final class ScrollBody extends JPanel implements Scrollable {
        /** True for the Cards and List views: they are as tall as the window and scroll inside, so the drawer stays. */
        private boolean fillHeight;

        void setFillHeight(boolean value) {
            fillHeight = value;
        }

        ScrollBody() {
            super(new BorderLayout());
            setBackground(ColorScheme.DARK_GRAY_COLOR);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return SCROLL_UNIT;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(SCROLL_UNIT, visibleRect.height - 40);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return fillHeight;
        }
    }
}
