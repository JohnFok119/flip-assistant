package com.flipassistant.controller;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.local.LocalTradeTracker;
import com.flipassistant.model.*;
import com.flipassistant.prices.PricePoller;
import com.flipassistant.rs.*;
import com.flipassistant.ui.*;
import com.flipassistant.ui.flipsdialog.FlipsDialogController;
import com.google.gson.Gson;
import com.google.inject.Provides;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.*;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.events.*;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ClientShutdown;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.*;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;

import javax.inject.Inject;
import java.time.Instant;
import javax.swing.*;
import java.awt.image.BufferedImage;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@PluginDescriptor(
		name = "Flip Assistant",
		description = "Flip suggestions, price graphs and profit tracking",
		internalName = "flip-assistant"
)
public class FlipAssistantPlugin extends Plugin {

	@Inject
	private FlipAssistantConfig config;
	@Inject
	private Client client;
	@Inject
	private ClientThread clientThread;
	@Inject
	@Named("flipAssistantExecutor")
	private ScheduledExecutorService executorService;
	@Inject
	private ClientToolbar clientToolbar;
	@Inject
	private Persistance persistance;
	@Inject
	private com.flipassistant.log.SuggestionLogger suggestionLogger;
	@Inject
	private GrandExchange grandExchange;
	@Inject
	private GrandExchangeCollectHandler grandExchangeCollectHandler;
	@Inject
	private GrandExchangeOfferEventHandler offerEventHandler;
	@Inject
	private ItemSinkTracker itemSinkTracker;
	@Inject
	private AccountStatusManager accountStatusManager;
	@Inject
	private SuggestionController suggestionController;
	@Inject
	private SuggestionManager suggestionManager;
	@Inject
	private KeybindHandler keybindHandler;
	@Inject
	private OverlayManager overlayManager;
	@Inject
	private HighlightController highlightController;
	@Inject
	private GameUiChangesHandler gameUiChangesHandler;
	@Inject
	private OsrsLoginManager osrsLoginManager;
	@Inject
	private FlipManager flipManager;
	@Inject
	private SessionManager sessionManager;
	@Inject
	private GrandExchangeUncollectedManager grandExchangeUncollectedManager;
	@Inject
	private TransactionManager transactionManager;
	@Inject
	private LocalAccounts localAccounts;
	@Inject
	private OfferManager offerManager;
	@Inject
	private TooltipController tooltipController;
  	@Inject
	private MenuHandler menuHandler;
	@Inject
	private FlipsDialogController flipsDialogController;
	@Inject
	private com.flipassistant.ui.livegraphs.LiveGraphsWindow liveGraphsWindow;
	@Inject
	private SlotProfitColorizer slotProfitColorizer;
	@Inject
	private GrandExchangeOpenRS grandExchangeOpenRS;
	@Inject
	private OsrsLoginRS osrsLoginRS;
	@Inject
	private FlipAssistantConfigRS configRS;
	@Inject
	private InventorySlotTooltipOverlay inventorySlotTooltipOverlay;
	@Inject
	private InventoryPortfolioBadgeOverlay inventoryPortfolioBadgeOverlay;
	@Inject
	private BankStateRS bankStateRS;
	@Inject
	private GeHistoryStateRS geHistoryStateRS;
	@Inject
	private PlayerLocationController playerLocationController;
	@Inject
	private PricePoller pricePoller;
	@Inject
	private com.flipassistant.model.SuggestionPreferencesManager suggestionPreferencesManager;
	@Inject
	private ItemController itemController;
	@Inject
	private LocalTradeTracker localTradeTracker;
	@Inject
	private com.flipassistant.local.EngineAdapter engineAdapter;
	@Inject
	private com.flipassistant.alch.AlchTracker alchTracker;

	// We use our own ThreadPool since the default ScheduledExecutorService only has a single thread and we don't want to block it
	@Provides
	@Singleton
	@Named("flipAssistantExecutor")
	public ScheduledExecutorService provideCustomExecutorService() {
		// Not shut down in shutDown(): this singleton is reused when the plugin is disabled and re-enabled.
		AtomicInteger threadCount = new AtomicInteger();
		return Executors.newScheduledThreadPool(2, runnable -> {
			Thread thread = new Thread(runnable, "flip-assistant-" + threadCount.incrementAndGet());
			thread.setDaemon(true);
			return thread;
		});
	}

	@Provides
	@Singleton
	public ExecutorService provideExecutorService(@Named("flipAssistantExecutor") ScheduledExecutorService scheduledExecutor) {
		return scheduledExecutor;
	}

	@Provides
	@Singleton
	public Persistance providePersistance(Gson gson) throws java.io.IOException {
		return new Persistance(gson, getPluginDirectory());
	}

	private volatile ScheduledFuture<?> sessionStatsTask;
	private MainPanel mainPanel;
	private StatsPanelV2 statsPanel;
	private NavigationButton navButton;
	private final com.flipassistant.local.ReconcileTrigger reconcileTrigger = new com.flipassistant.local.ReconcileTrigger();

	@Override
	protected void startUp() throws Exception {
		suggestionPreferencesManager.start();
		itemController.start();
		pricePoller.start();
		keybindHandler.register();
		overlayManager.add(inventorySlotTooltipOverlay);
		overlayManager.add(inventoryPortfolioBadgeOverlay);
		highlightController.activate();
		// seems we need to delay instantiating the UI till here as otherwise the panels look different
		mainPanel = injector.getInstance(MainPanel.class);
		final BufferedImage icon = ImageUtil.loadImageResource(getClass(), "/icon-small.png");
		navButton = NavigationButton.builder()
				.tooltip("Flip Assistant")
				.icon(icon)
				.priority(3)
				.panel(mainPanel)
				.build();
		clientToolbar.addNavigation(navButton);
		suggestionController.setSidePanel(mainPanel.sidePanel);
		suggestionController.setMainPanel(mainPanel);
		suggestionController.setSuggestionPanel(mainPanel.sidePanel.suggestionPanel);
		grandExchangeCollectHandler.setSuggestionPanel(mainPanel.sidePanel.suggestionPanel);
		statsPanel = mainPanel.sidePanel.statsPanel;

		mainPanel.refresh();

		if(osrsLoginManager.getInvalidStateDisplayMessage() == null) {
			flipManager.setIntervalAccount(null);
			flipManager.setIntervalStartTime(sessionManager.getCachedSessionData().startTime);
		}
		flipsDialogController.initDialog(SwingUtilities.getWindowAncestor(mainPanel));
		// build the flips from the transactions stored on this computer
		executorService.submit(transactionManager::loadAll);
		// enabled while already logged in: the client will not fire the offer events again, so show the current offers
		clientThread.invokeLater(offerEventHandler::seedSlotStrip);
		sessionStatsTask = executorService.scheduleAtFixedRate(() ->
			clientThread.invoke(() -> {
				boolean loginValid = osrsLoginManager.isValidLoginState();
				if (loginValid) {
					AccountStatus accStatus = accountStatusManager.getAccountStatus();
					boolean isFlipping = accStatus != null && accStatus.currentlyFlipping();
					long cashStack = accStatus == null ? 0 : accStatus.currentCashStack();
					if(sessionManager.updateSessionStats(isFlipping, cashStack)) {
						mainPanel.sidePanel.statsPanel.refresh(false, osrsLoginManager.isValidLoginState());
					}
				}
			})
		, 2000, 1000, TimeUnit.MILLISECONDS);
	}

	@Override
	protected void shutDown() throws Exception {
		ScheduledFuture<?> statsTask = sessionStatsTask;
		if (statsTask != null) {
			statsTask.cancel(false);
			sessionStatsTask = null;
		}
		overlayManager.remove(inventorySlotTooltipOverlay);
		overlayManager.remove(inventoryPortfolioBadgeOverlay);
		pricePoller.stop();
		suggestionPreferencesManager.stop();
		itemController.stop();
		suggestionLogger.endSession(Instant.now().getEpochSecond());
		offerManager.saveAll();
		localTradeTracker.saveAll();
		highlightController.deactivateAndRemoveAll();
		clientThread.invokeLater(() -> slotProfitColorizer.resetAllSlots());
		clientToolbar.removeNavigation(navButton);
		liveGraphsWindow.dispose();
		flipsDialogController.dispose();
		keybindHandler.unregister();
	}

	@Provides
	public FlipAssistantConfig provideConfig(ConfigManager configManager) {
		return configManager.getConfig(FlipAssistantConfig.class);
	}

	//---------------------------- Event Handlers ----------------------------//
	@Subscribe
	public void onGrandExchangeOfferChanged(GrandExchangeOfferChanged event) {
		offerEventHandler.onGrandExchangeOfferChanged(event);
		clientThread.invokeLater(() -> highlightController.redraw());
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event) {
		boolean inventoryChanged = event.getContainerId() == InventoryID.INV;
		boolean bankChanged = event.getContainerId() == InventoryID.BANK;
		if (bankChanged) {
			reconcileTrigger.bankChanged();
		}

		if (bankChanged || (inventoryChanged && isBankOpen())) {
			bankStateRS.onGameTick();
			clientThread.invokeLater(() -> highlightController.redraw());
		}
		if (bankChanged && playerLocationController.isNearGE()) {
			suggestionManager.setSuggestionNeeded(true);
		}

		if (event.getContainerId() == InventoryID.INV && grandExchange.isOpen()) {
			suggestionManager.setSuggestionNeeded(true);
			clientThread.invokeLater(() -> highlightController.redraw());
		}
	}

	/** The bank was just seen: lower tracked holdings to what the player really owns (missed GE fills). */
	private void reconcileHeldQuantities() {
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		if (bank == null) {
			return;
		}
		long account = client.getAccountHash();
		java.util.Map<Integer, Long> inventoryUnits = com.flipassistant.model.Inventory.fromRunelite(client.getItemContainer(InventoryID.INV), client).getItemAmounts();
		java.util.Map<Integer, Long> bankUnits = containerUnits(bank);
		java.util.List<com.flipassistant.local.HoldingsReconciler.GeSlot> slots = new java.util.ArrayList<>();
		GrandExchangeOffer[] offers = client.getGrandExchangeOffers();
		if (offers != null) {
			for (GrandExchangeOffer o : offers) {
				if (o == null || o.getState() == GrandExchangeOfferState.EMPTY) {
					continue;
				}
				GrandExchangeOfferState st = o.getState();
				boolean buy = st == GrandExchangeOfferState.BUYING || st == GrandExchangeOfferState.BOUGHT
						|| st == GrandExchangeOfferState.CANCELLED_BUY;
				slots.add(new com.flipassistant.local.HoldingsReconciler.GeSlot(
						o.getItemId(), buy, o.getTotalQuantity(), o.getQuantitySold()));
			}
		}
		localTradeTracker.reconcileHeld(account,
				com.flipassistant.local.HoldingsReconciler.ownedUnits(inventoryUnits, bankUnits, slots));
	}

	private static java.util.Map<Integer, Long> containerUnits(ItemContainer container) {
		java.util.Map<Integer, Long> out = new java.util.HashMap<>();
		if (container == null) {
			return out;
		}
		for (Item item : container.getItems()) {
			if (item != null && item.getId() > 0 && item.getQuantity() > 0) {
				out.merge(item.getId(), (long) item.getQuantity(), Long::sum);
			}
		}
		return out;
	}

	private boolean isBankOpen() {
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		return bank != null && !bank.isHidden();
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (reconcileTrigger.shouldRun(client.getItemContainer(InventoryID.BANK) != null, client.getAccountHash())) {
			reconcileHeldQuantities();
		}
		bankStateRS.onGameTick();
		geHistoryStateRS.onGameTick(client);
		grandExchangeOpenRS.set(grandExchange.isOpen());

		suggestionController.onGameTick();
		offerEventHandler.onGameTick();
		osrsLoginRS.set(osrsLoginRS.get().nextState(client));
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event) {
		gameUiChangesHandler.onBeforeRender(event);
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event) {
		alchTracker.onMenuOptionClicked(event); // observes only
		int slot = grandExchange.getOpenSlot();
		grandExchangeCollectHandler.handleCollect(event, slot);
		gameUiChangesHandler.handleMenuOptionClicked(event);
	}

	@Subscribe
	public void onStatChanged(StatChanged event) {
		alchTracker.onStatChanged(event);
	}

	@Subscribe
	public void onScriptPostFired(ScriptPostFired e) {
		tooltipController.tooltip(e);
		gameUiChangesHandler.onScriptPostFired(e);
	}

	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event) {
		menuHandler.injectPriceGraphMenuEntry(event);
		menuHandler.injectConfirmMenuEntry(event);
		menuHandler.injectSlotActionSwapMenuEntry(event);
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event) {
		gameUiChangesHandler.onWidgetLoaded(event);
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event) {
		gameUiChangesHandler.onWidgetClosed(event);
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event) {
		gameUiChangesHandler.onVarbitChanged(event);
	}

	@Subscribe
	public void onVarClientStrChanged(VarClientStrChanged event) {
		gameUiChangesHandler.onVarClientStrChanged(event);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		switch (event.getGameState())
		{
			case LOGIN_SCREEN:
				alchTracker.onLogout();
				suggestionLogger.endSession(Instant.now().getEpochSecond());
				itemSinkTracker.reset();
				sessionManager.reset();
				suggestionManager.reset();
				osrsLoginManager.reset();
				accountStatusManager.reset();
				grandExchangeUncollectedManager.reset();
				engineAdapter.clearComputation();
				statsPanel.refresh(true, osrsLoginManager.isValidLoginState());
				osrsLoginRS.set(osrsLoginRS.get().nextState(client));
				mainPanel.refresh();
				break;
			case LOGGING_IN:
			case HOPPING:
			case CONNECTION_LOST:
				osrsLoginManager.setLastLoginTick(client.getTickCount());
				osrsLoginRS.set(osrsLoginRS.get().nextState(client));
				break;
			case LOGGED_IN:
				alchTracker.onLoggedIn();
				// we want to update the flips panel on login but unfortunately the display name
				// is not available immediately so schedule what we need to do here for in the future
				// todo: move to just using the accountHash which is available immediately to simply things
				clientThread.invokeLater(() -> {
					if (client.getGameState() != GameState.LOGGED_IN) {
						return true;
					}
					final String name = osrsLoginManager.getPlayerDisplayName();
					if(name == null) {
						return false;
					}
					statsPanel.resetIntervalDropdownToSession();
					if (osrsLoginManager.isValidLoginState()) {
						// remember this account (by its account hash) so its flips and transactions can be shown
						int accountId = localAccounts.register(osrsLoginManager.getAccountHash(), name);
						flipManager.setIntervalAccount(accountId);
						suggestionLogger.startSession(osrsLoginManager.getAccountHash(), accountId, Instant.now().getEpochSecond());
					} else {
						flipManager.setIntervalAccount(null);
					}
					flipManager.setIntervalStartTime(sessionManager.getCachedSessionData().startTime);
					statsPanel.refresh(true, osrsLoginManager.isValidLoginState());
					mainPanel.refresh();
					SwingUtilities.invokeLater(() -> mainPanel.sidePanel.flipsTab.seedSlotStrip());
					return true;
				});
		}
	}

	@Subscribe
	public void onVarClientIntChanged(VarClientIntChanged event) {
		gameUiChangesHandler.onVarClientIntChanged(event);
	}

	@Subscribe
	public void onClientShutdown(ClientShutdown clientShutdownEvent) {
		log.debug("client shutdown event received");
		suggestionLogger.endSession(Instant.now().getEpochSecond());
		offerManager.saveAll();
		localTradeTracker.saveAll();
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event) {
		if (event.getGroup().equals("flipassistant")) {
			log.debug("flip assistant config changed event received");
			configRS.forceSet(config);
			if (event.getKey().equals("developerLogging") || event.getKey().equals("profitAmountColor") || event.getKey().equals("lossAmountColor")) {
				mainPanel.sidePanel.statsPanel.refresh(true, osrsLoginManager.isValidLoginState());
			}
			if (event.getKey().equals("suggestionHighlights")) {
				clientThread.invokeLater(() -> highlightController.redraw());
			}
			if (event.getKey().equals("slotPriceColorEnabled")) {
				handleSlotPriceColorConfigChange();
			}
			if (event.getKey().equals("slotPriceProfitableColor") || event.getKey().equals("slotPriceUnprofitableColor")) {
				clientThread.invokeLater(() -> {
					slotProfitColorizer.updateAllSlots();
					highlightController.redraw();
				});
			}
		}
	}

	private void handleSlotPriceColorConfigChange() {
		if (config.slotPriceColorEnabled()) {
			clientThread.invokeLater(() -> slotProfitColorizer.updateAllSlots());
		} else {
			clientThread.invokeLater(() -> slotProfitColorizer.resetAllSlots());
		}
	}
}
