package com.giveawayselector;

import com.google.inject.Provides;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ScheduledExecutorService;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.LinkBrowser;

@Slf4j
@PluginDescriptor(
	name = "Giveaway Selector",
	description = "Visually selects a giveaway prize from bank items",
	tags = {"bank", "giveaway", "prize", "random", "selector"}
)
public class GiveawaySelectorPlugin extends Plugin
{
	enum SpinState
	{
		IDLE,
		SPINNING,
		FINISHED
	}

	/** Coin amount whose sprite is the big pile of coins. */
	private static final int NAV_ICON_COIN_AMOUNT = 10_000;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private GiveawaySelectorConfig config;

	@Inject
	private GiveawaySelectorOverlay selectorOverlay;

	@Inject
	private GiveawayBankHighlightOverlay bankHighlightOverlay;

	@Inject
	private GiveawaySelectorSoundPlayer soundPlayer;

	@Inject
	private ScheduledExecutorService executor;

	// SecureRandom so giveaway results can't be predicted from earlier rolls
	private final Random random = new SecureRandom();

	private GiveawaySelectorPanel panel;
	private GiveawayHistory history;
	/** The current winner's turn, or null when there isn't one. */
	private GiveawayTurn turn;
	private NavigationButton navButton;
	private Timer spinTimer;
	private Timer idleTimer;
	private List<GiveawayPrize> prizePool = Collections.emptyList();
	private boolean overlaysRegistered;
	private GiveawaySpinPlan spinPlan;
	private int spinIndex;
	private int spinStepsDone;
	private int lastPoolSize;

	@Getter
	private volatile SpinState spinState = SpinState.IDLE;

	/** False once the idle timeout hides the overlay; the panel keeps showing the winner. */
	@Getter
	private volatile boolean overlayVisible;

	@Getter
	private volatile GiveawayPrize currentPrize;

	@Getter
	private volatile GiveawayPrize selectedPrize;

	/** "Let it ride!" rolls left in the current turn, for the overlay. */
	@Getter
	private volatile int turnRollsLeft;

	/** "Let it ride!" rolls the current turn allows, for the overlay; 0 when the feature is off. */
	@Getter
	private volatile int turnExtraRolls;

	/** Whether "Let it ride!" can be pressed right now, for the overlay. */
	@Getter
	private volatile boolean turnCanRide;

	/** Whether the current turn's prize has been accepted, for the overlay. */
	@Getter
	private volatile boolean turnAccepted;

	@Provides
	GiveawaySelectorConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(GiveawaySelectorConfig.class);
	}

	@Override
	protected void startUp()
	{
		history = injector.getInstance(GiveawayHistory.class);
		panel = injector.getInstance(GiveawaySelectorPanel.class);
		panel.init(this, history, isRulesNoticeAccepted());
		updateRolls();
		history.load(panel::refreshHistory);

		addNavigationButtonWhenIconLoads();
		registerOverlays();
		reloadSounds();
		log.debug("Giveaway Selector started");
	}

	@Override
	protected void shutDown()
	{
		stopSpinTimer();
		stopIdleTimer();
		unregisterOverlays();
		if (navButton != null)
		{
			clientToolbar.removeNavigation(navButton);
			navButton = null;
		}
		soundPlayer.unload();
		spinState = SpinState.IDLE;
		overlayVisible = false;
		currentPrize = null;
		selectedPrize = null;
		prizePool = Collections.emptyList();
		turn = null;
		history = null;
		panel = null;
		log.debug("Giveaway Selector stopped");
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!GiveawaySelectorConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}

		if ("customSounds".equals(event.getKey()))
		{
			reloadSounds();
		}
		else if ("rollsPerWinner".equals(event.getKey()))
		{
			SwingUtilities.invokeLater(() ->
			{
				// A turn in progress keeps the limit it started with
				if (panel != null && turn == null)
				{
					updateRolls();
				}
			});
		}
		else if ("historyRowsShown".equals(event.getKey()))
		{
			SwingUtilities.invokeLater(() ->
			{
				if (panel != null)
				{
					panel.resetHistoryRows();
				}
			});
		}
		else if ("showHighAlch".equals(event.getKey()))
		{
			// Config events can arrive off the Swing thread; the panel may be gone if the plugin stopped
			SwingUtilities.invokeLater(() ->
			{
				if (panel != null)
				{
					panel.refreshValues();
				}
			});
		}
	}

	private void reloadSounds()
	{
		final boolean useCustom = config.customSounds();
		executor.execute(() ->
		{
			GiveawaySelectorSoundPlayer.createCustomSoundDirectory();
			soundPlayer.load(useCustom);
		});
	}

	/**
	 * Records the current winner in the history. Prizes passed on with "Let it ride!" are never
	 * recorded because a turn can only be accepted once, and only for its current result.
	 */
	void acceptWinner(String typedName)
	{
		if (spinState != SpinState.FINISHED || selectedPrize == null || turn == null || turn.isAccepted())
		{
			return;
		}

		turn.markAccepted();
		final GiveawayPrize prize = selectedPrize;
		final String itemName = GiveawayHistory.cleanItemName(prize.getName());
		final GiveawayWin win = new GiveawayWin(System.currentTimeMillis(), prize.getItemId(),
			itemName != null ? itemName : "Unknown item",
			prize.getQuantity(), prize.getGeValue(), prize.getHaValue(), GiveawayHistory.sanitizeName(typedName),
			turn.getRollsUsed());
		history.add(win);
		panel.showAccepted(win);
		panel.refreshHistory();
		updateRolls();
	}

	/** True while a winner has rolled but not accepted, so starting over would discard their turn. */
	boolean isTurnUnresolved()
	{
		return turn != null && !turn.isAccepted() && spinState == SpinState.FINISHED;
	}

	/** Clears the list in the panel; winners.csv and the all-time totals are kept. */
	void clearHistoryList()
	{
		history.clearList();
		panel.refreshHistory();
	}

	/** Deletes every winner record, including winners.csv. */
	void deleteAllRecords()
	{
		history.deleteAllRecords();
		panel.refreshHistory();
	}

	void openFolder()
	{
		executor.execute(() ->
		{
			GiveawaySelectorSoundPlayer.createCustomSoundDirectory();
			LinkBrowser.open(GiveawayHistory.DIRECTORY.toString());
		});
	}

	private boolean isRulesNoticeAccepted()
	{
		return config.acceptedRulesNotice() >= GiveawaySelectorConfig.RULES_NOTICE_VERSION;
	}

	void acceptRulesNotice()
	{
		configManager.setConfiguration(GiveawaySelectorConfig.GROUP, "acceptedRulesNotice",
			GiveawaySelectorConfig.RULES_NOTICE_VERSION);
		panel.showRulesNotice(false);
	}

	void startRoll()
	{
		if (!isRulesNoticeAccepted())
		{
			return;
		}

		stopIdleTimer();
		clientThread.invoke(() ->
		{
			final List<GiveawayPrize> prizes = collectBankPrizes();
			SwingUtilities.invokeLater(() -> beginTurn(prizes));
		});
	}

	/** Uses one of the winner's extra rolls to roll again, skipping prizes already rolled this turn. */
	void letItRide()
	{
		if (!isRulesNoticeAccepted() || turn == null || spinState != SpinState.FINISHED || !turn.canLetItRide())
		{
			return;
		}

		stopIdleTimer();
		turn.useExtraRoll();
		beginSpin(turn.remainingItems());
	}

	private void beginTurn(List<GiveawayPrize> prizes)
	{
		turn = prizes.isEmpty() ? null : new GiveawayTurn(prizes, config.rollsPerWinner());
		beginSpin(prizes);
	}

	/** Shows the current turn's rolls in the panel and overlay. */
	private void updateRolls()
	{
		turnExtraRolls = turn != null ? turn.getExtraRolls() : config.rollsPerWinner();
		turnRollsLeft = turn != null ? turn.getRollsLeft() : turnExtraRolls;
		final boolean canRide = turn != null && spinState == SpinState.FINISHED && turn.canLetItRide();
		turnCanRide = canRide;
		turnAccepted = turn != null && turn.isAccepted();
		final boolean turnOpen = turn != null && !turn.isAccepted();
		final boolean outOfPrizes = turn != null && turn.getRollsLeft() > 0 && turn.remainingItems().isEmpty();
		panel.showRolls(turnRollsLeft, turnExtraRolls, canRide, turnOpen, outOfPrizes);
	}

	void clear()
	{
		stopSpinTimer();
		stopIdleTimer();
		soundPlayer.stopAll();
		spinState = SpinState.IDLE;
		overlayVisible = false;
		turn = null;
		currentPrize = null;
		selectedPrize = null;
		panel.showIdle(lastPoolSize);
		updateRolls();
	}

	private List<GiveawayPrize> collectBankPrizes()
	{
		if (config.prizeScope() == GiveawaySelectorConfig.PrizeScope.ENTIRE_BANK)
		{
			return collectEntireBankPrizes();
		}

		return collectVisibleBankPrizes();
	}

	private List<GiveawayPrize> collectVisibleBankPrizes()
	{
		final Widget bankItems = client.getWidget(InterfaceID.Bankmain.ITEMS);
		if (bankItems == null || bankItems.isHidden())
		{
			return Collections.emptyList();
		}

		final Widget[] children = bankItems.getDynamicChildren();
		if (children == null)
		{
			return Collections.emptyList();
		}

		final List<GiveawayPrize> prizes = new ArrayList<>();
		for (Widget child : children)
		{
			if (child == null || child.isHidden())
			{
				continue;
			}

			final GiveawayPrize prize = buildPrize(child.getItemId(), child.getItemQuantity());
			if (prize == null)
			{
				continue;
			}

			prizes.add(prize);
		}

		return prizes;
	}

	private List<GiveawayPrize> collectEntireBankPrizes()
	{
		final ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		if (bank == null)
		{
			return Collections.emptyList();
		}

		final List<GiveawayPrize> prizes = new ArrayList<>();
		for (Item item : bank.getItems())
		{
			final GiveawayPrize prize = buildPrize(item.getId(), item.getQuantity());
			if (prize != null)
			{
				prizes.add(prize);
			}
		}

		return prizes;
	}

	private GiveawayPrize buildPrize(int itemId, int quantity)
	{
		if (itemId <= 0 || itemId == ItemID.BANK_FILLER)
		{
			return null;
		}

		final ItemComposition composition = itemManager.getItemComposition(itemId);
		if (composition == null)
		{
			return null;
		}

		// Bank placeholders mean the player has none of the item, so they can't be given away
		final boolean placeholder = composition.getPlaceholderTemplateId() != -1;
		if (placeholder || quantity <= 0)
		{
			return null;
		}

		if (config.tradeableOnly() && !composition.isTradeable())
		{
			return null;
		}

		final GiveawayPrize prize = new GiveawayPrize(itemId, quantity, composition.getName(),
			itemManager.getItemPrice(itemId), composition.getHaPrice());
		if (prize.getGeValue() < config.minimumGeValue())
		{
			return null;
		}

		return prize;
	}

	private void beginSpin(List<GiveawayPrize> prizes)
	{
		stopSpinTimer();
		soundPlayer.stopAll();
		prizePool = prizes;
		lastPoolSize = prizes.size();

		if (prizes.isEmpty())
		{
			spinState = SpinState.IDLE;
			overlayVisible = false;
			currentPrize = null;
			selectedPrize = null;
			panel.showNoItems();
			updateRolls();
			return;
		}

		spinState = SpinState.SPINNING;
		overlayVisible = true;
		// The plan draws the winner first, uniformly; the animation is then arranged to land on it
		spinPlan = GiveawaySpinPlan.create(random, prizes.size(), config.spinLength());
		spinIndex = spinPlan.getStartIndex();
		spinStepsDone = 0;
		selectedPrize = prizes.get(spinPlan.getWinnerIndex());
		currentPrize = prizes.get(spinIndex);

		panel.showSpinning(prizes.size());
		panel.showCurrent(currentPrize, prizes.size());
		updateRolls();
		spinTimer = new Timer(spinPlan.delayAfter(0), event -> advanceSpin());
		spinTimer.setRepeats(true);
		spinTimer.start();
	}

	private void advanceSpin()
	{
		if (prizePool.isEmpty())
		{
			clear();
			return;
		}

		if (spinStepsDone >= spinPlan.getSteps())
		{
			stopSpinTimer();
			spinState = SpinState.FINISHED;
			currentPrize = selectedPrize;
			if (turn != null)
			{
				turn.recordRolled(selectedPrize);
			}
			panel.showWinner(selectedPrize, prizePool.size());
			updateRolls();
			soundPlayer.play(chooseResultSound(selectedPrize), config.soundVolume());
			startIdleTimer();
			return;
		}

		spinIndex++;
		spinStepsDone++;
		currentPrize = prizePool.get(spinIndex % prizePool.size());
		panel.showCurrent(currentPrize, prizePool.size());
		soundPlayer.play(GiveawaySelectorSoundPlayer.Sound.SCROLLING, config.soundVolume());

		spinTimer.setDelay(spinPlan.delayAfter(spinStepsDone));
	}

	private GiveawaySelectorSoundPlayer.Sound chooseResultSound(GiveawayPrize prize)
	{
		final long value = prize.getSoundValue();
		if (value >= config.rarePrizeThreshold())
		{
			return GiveawaySelectorSoundPlayer.Sound.RARE_PRIZE;
		}
		if (value >= config.prizeThreshold())
		{
			return GiveawaySelectorSoundPlayer.Sound.PRIZE;
		}
		if (value >= config.badPrizeThreshold())
		{
			return GiveawaySelectorSoundPlayer.Sound.BAD_PRIZE;
		}
		return GiveawaySelectorSoundPlayer.Sound.REALLY_BAD_PRIZE;
	}

	private void stopSpinTimer()
	{
		if (spinTimer != null)
		{
			spinTimer.stop();
			spinTimer = null;
		}
	}

	private void startIdleTimer()
	{
		stopIdleTimer();
		final int timeout = config.idleTimeout();
		if (timeout <= 0)
		{
			return;
		}

		idleTimer = new Timer(timeout * 1000, event ->
		{
			// Only hide the overlays; the panel keeps the winner so it can still be accepted
			overlayVisible = false;
			stopIdleTimer();
		});
		idleTimer.setRepeats(false);
		idleTimer.start();
	}

	private void stopIdleTimer()
	{
		if (idleTimer != null)
		{
			idleTimer.stop();
			idleTimer = null;
		}
	}

	private void registerOverlays()
	{
		if (overlaysRegistered)
		{
			return;
		}

		overlayManager.add(selectorOverlay);
		overlayManager.add(bankHighlightOverlay);
		overlaysRegistered = true;
	}

	private void unregisterOverlays()
	{
		if (!overlaysRegistered)
		{
			return;
		}

		overlayManager.remove(selectorOverlay);
		overlayManager.remove(bankHighlightOverlay);
		overlaysRegistered = false;
	}

	/**
	 * Uses the game's coin pile sprite as the sidebar icon. The sidebar copies the icon when the button
	 * is added, so wait for the sprite to finish loading first.
	 */
	private void addNavigationButtonWhenIconLoads()
	{
		final GiveawaySelectorPanel sessionPanel = panel;
		final AsyncBufferedImage coins = itemManager.getImage(ItemID.COINS, NAV_ICON_COIN_AMOUNT, false);
		coins.onLoaded(() -> SwingUtilities.invokeLater(() ->
		{
			// Skip if the plugin was stopped (or restarted) while the sprite loaded
			if (panel != sessionPanel || navButton != null)
			{
				return;
			}

			navButton = NavigationButton.builder()
				.tooltip("Giveaway Selector")
				.icon(coins)
				.priority(7)
				.panel(panel)
				.build();
			clientToolbar.addNavigation(navButton);
		}));
	}
}
