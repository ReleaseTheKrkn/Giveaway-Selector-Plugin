package com.giveawayselector;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.inject.Inject;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.QuantityFormatter;

class GiveawaySelectorPanel extends PluginPanel
{
	private static final NumberFormat NUMBER_FORMAT = NumberFormat.getIntegerInstance();
	private static final DateTimeFormatter ROW_TIME = DateTimeFormatter.ofPattern("MMM d, HH:mm");
	/** Upper limit for "Show more", so a huge list can't slow the panel down; winners.csv has everything. */
	private static final int MAX_HISTORY_ROWS = 200;

	private final ItemManager itemManager;
	private final GiveawaySelectorConfig config;
	/** The prize currently shown, so its value line can be redrawn when settings change. */
	private GiveawayPrize shownPrize;
	private final JLabel statusLabel = new JLabel("Ready");
	private final JLabel poolLabel = new JLabel("Open your bank and start a selection");
	private final JLabel iconLabel = new JLabel();
	private final JLabel prizeNameLabel = new JLabel("No prize selected");
	private final JLabel prizeValueLabel = new JLabel(" ");
	private final JTextField winnerField = new JTextField();
	private final JButton acceptButton = new JButton("Accept winner");
	private final JLabel acceptStatusLabel = new JLabel(" ");
	private final JButton startButton = new JButton("Roll it");
	private final JButton redrawButton = new JButton("Let it ride!");
	private final JButton clearButton = new JButton("Clear");
	private final JLabel rollsLabel = new JLabel(" ");
	/** The "Let it ride!" button and its rolls line, hidden when rolls per winner is 0. */
	private final JPanel rideGroup = new JPanel();
	private final JLabel historySummaryLabel = new JLabel("Loading...");
	private final JPanel historyList = new JPanel();
	private final JButton clearHistoryButton = new JButton("Clear list");
	private final JButton moreButton = new JButton("More...");
	private final JPopupMenu moreMenu = new JPopupMenu();
	private final JMenuItem openFolderItem = new JMenuItem("Open folder");
	private final JMenuItem deleteAllItem = new JMenuItem("Delete all winner records...");
	/** How many history rows are shown now; "Show more" raises it, settings changes reset it. */
	private int historyRowsShown;

	private GiveawaySelectorPlugin plugin;
	private GiveawayHistory history;

	@Inject
	GiveawaySelectorPanel(ItemManager itemManager, GiveawaySelectorConfig config)
	{
		super();
		this.itemManager = itemManager;
		this.config = config;
	}

	/** Shown until the user accepts the rules notice; the giveaway controls stay hidden until then. */
	static final String RULES_NOTICE_HTML = "<html><body style='width: 170px'>"
		+ "<b>For free giveaways of your own items only.</b><br><br>"
		+ "This plugin must <b>never</b> be used for gambling, bets, wagers, staking, dicing, "
		+ "paid raffles, entries that cost anything, or <i>re-roll giveaways</i> where people tip or pay "
		+ "(in game or with real money) to have the result redrawn.<br><br>"
		+ "Jagex's Game Rules on <b>Games of Chance</b> say: \"You must not advertise, organise, promote, "
		+ "or take part in any games of chance.\" Paid re-roll giveaways also break the "
		+ "<b>Real World Trading</b> rules. Breaking these rules can get accounts permanently banned.<br><br>"
		+ "Jagex only allows giveaways that are \"run with good intent, simple mechanics and must be "
		+ "freely open to everyone.\"<br><br>"
		+ "You are responsible for how you use this plugin."
		+ "</body></html>";

	private final JPanel rulesNotice = new JPanel();
	private final JPanel mainContent = new JPanel();

	void init(GiveawaySelectorPlugin plugin, GiveawayHistory history, boolean rulesAccepted)
	{
		this.plugin = plugin;
		this.history = history;

		setBorder(new EmptyBorder(10, 10, 10, 10));
		setLayout(new BorderLayout(0, 10));
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		final JPanel content = mainContent;
		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		content.setBackground(ColorScheme.DARK_GRAY_COLOR);

		addRow(content, buildHeader());
		content.add(Box.createVerticalStrut(10));
		addRow(content, buildPrizePanel());
		content.add(Box.createVerticalStrut(8));
		addRow(content, buildAcceptPanel());
		content.add(Box.createVerticalStrut(10));
		addRow(content, buildControls());
		content.add(Box.createVerticalStrut(16));
		addRow(content, buildHistoryPanel());

		buildRulesNotice();
		final JPanel pages = new JPanel();
		pages.setLayout(new BoxLayout(pages, BoxLayout.Y_AXIS));
		pages.setBackground(ColorScheme.DARK_GRAY_COLOR);
		addRow(pages, rulesNotice);
		addRow(pages, content);
		add(pages, BorderLayout.NORTH);

		redrawButton.setEnabled(false);
		setAcceptEnabled(false);
		showRulesNotice(!rulesAccepted);
	}

	private void buildRulesNotice()
	{
		rulesNotice.setLayout(new BoxLayout(rulesNotice, BoxLayout.Y_AXIS));
		rulesNotice.setBackground(ColorScheme.DARK_GRAY_COLOR);

		final JLabel title = new JLabel("Before you start");
		title.setForeground(ColorScheme.BRAND_ORANGE);
		title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));

		final JLabel text = new JLabel(RULES_NOTICE_HTML);
		text.setForeground(ColorScheme.TEXT_COLOR);

		final JButton agree = new JButton("I understand and agree");
		agree.setToolTipText("Agree to only use this plugin for free giveaways, never for gambling");
		agree.addActionListener(event -> plugin.acceptRulesNotice());

		addRow(rulesNotice, title);
		rulesNotice.add(Box.createVerticalStrut(10));
		addRow(rulesNotice, text);
		rulesNotice.add(Box.createVerticalStrut(12));
		addRow(rulesNotice, agree);
	}

	void showRulesNotice(boolean show)
	{
		rulesNotice.setVisible(show);
		mainContent.setVisible(!show);
		revalidate();
		repaint();
	}

	private JPanel buildHeader()
	{
		final JPanel header = new JPanel();
		header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
		header.setBackground(ColorScheme.DARK_GRAY_COLOR);

		statusLabel.setForeground(ColorScheme.BRAND_ORANGE);
		statusLabel.setFont(statusLabel.getFont().deriveFont(Font.BOLD, 18f));
		poolLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);

		addRow(header, statusLabel);
		header.add(Box.createVerticalStrut(4));
		addRow(header, poolLabel);
		return header;
	}

	private JPanel buildPrizePanel()
	{
		final JPanel prizePanel = new JPanel(new GridBagLayout());
		prizePanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		prizePanel.setBorder(BorderFactory.createEmptyBorder(12, 10, 12, 10));

		iconLabel.setPreferredSize(new Dimension(48, 48));
		iconLabel.setHorizontalAlignment(SwingConstants.CENTER);
		prizeNameLabel.setForeground(ColorScheme.TEXT_COLOR);
		prizeNameLabel.setFont(prizeNameLabel.getFont().deriveFont(Font.BOLD));
		prizeValueLabel.setForeground(ColorScheme.GRAND_EXCHANGE_PRICE);

		final GridBagConstraints c = new GridBagConstraints();
		c.gridx = 0;
		c.gridy = 0;
		c.gridheight = 2;
		c.anchor = GridBagConstraints.NORTHWEST;
		c.insets.set(0, 0, 0, 8);
		prizePanel.add(iconLabel, c);

		c.gridx = 1;
		c.gridheight = 1;
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		c.insets.set(2, 0, 0, 0);
		prizePanel.add(prizeNameLabel, c);

		c.gridy = 1;
		c.insets.set(4, 0, 0, 0);
		prizePanel.add(prizeValueLabel, c);
		return prizePanel;
	}

	private JPanel buildAcceptPanel()
	{
		final JPanel panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setBackground(ColorScheme.DARK_GRAY_COLOR);

		final JLabel nameLabel = new JLabel("Winner's name (optional)");
		nameLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		winnerField.setToolTipText("OSRS or Twitch name, saved with the win. Letters, numbers, spaces, - and _ only, up to 25 characters.");
		winnerField.addActionListener(event -> acceptButton.doClick());
		acceptButton.setToolTipText("Save this winner to the giveaway history");
		acceptButton.addActionListener(event -> plugin.acceptWinner(winnerField.getText()));
		acceptStatusLabel.setForeground(ColorScheme.PROGRESS_COMPLETE_COLOR);

		addRow(panel, nameLabel);
		panel.add(Box.createVerticalStrut(4));
		addRow(panel, winnerField);
		panel.add(Box.createVerticalStrut(6));
		addRow(panel, acceptButton);
		panel.add(Box.createVerticalStrut(4));
		addRow(panel, acceptStatusLabel);
		return panel;
	}

	private JPanel buildControls()
	{
		final JPanel controls = new JPanel();
		controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
		controls.setBackground(ColorScheme.DARK_GRAY_COLOR);

		startButton.addActionListener(event -> startNewTurn());
		redrawButton.setToolTipText("Use one of this winner's rolls to roll again. Prizes already rolled"
			+ " this turn are skipped. Never in exchange for tips or payment.");
		redrawButton.addActionListener(event -> plugin.letItRide());
		clearButton.addActionListener(event -> plugin.clear());
		rollsLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		rollsLabel.setHorizontalAlignment(SwingConstants.CENTER);

		rideGroup.setLayout(new BoxLayout(rideGroup, BoxLayout.Y_AXIS));
		rideGroup.setBackground(ColorScheme.DARK_GRAY_COLOR);
		rideGroup.add(Box.createVerticalStrut(6));
		addRow(rideGroup, redrawButton);
		rideGroup.add(Box.createVerticalStrut(2));
		addRow(rideGroup, rollsLabel);

		addRow(controls, startButton);
		addRow(controls, rideGroup);
		controls.add(Box.createVerticalStrut(6));
		addRow(controls, clearButton);
		return controls;
	}

	private void startNewTurn()
	{
		if (plugin.isTurnUnresolved())
		{
			final int choice = JOptionPane.showConfirmDialog(this,
				"This winner hasn't accepted a prize yet. Discard this winner's turn and roll for a new winner?",
				"Discard this winner's turn?", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
			if (choice != JOptionPane.YES_OPTION)
			{
				return;
			}
		}
		plugin.startRoll();
	}

	/**
	 * Shows the current turn's rolls.
	 *
	 * @param rollsLeft   "Let it ride!" rolls the winner has left
	 * @param extraRolls  "Let it ride!" rolls per winner; 0 hides the button
	 * @param canRide     whether "Let it ride!" can be pressed right now
	 * @param turnOpen    whether a winner's turn is in progress (rolled, not accepted)
	 * @param outOfPrizes whether every eligible item has already been rolled this turn
	 */
	void showRolls(int rollsLeft, int extraRolls, boolean canRide, boolean turnOpen, boolean outOfPrizes)
	{
		rideGroup.setVisible(extraRolls > 0);
		redrawButton.setEnabled(canRide);
		redrawButton.setText(turnOpen && rollsLeft == 0 ? "No rolls left" : "Let it ride!");
		rollsLabel.setText("Rolls left: " + rollsLeft + " of " + extraRolls + (outOfPrizes ? " (no other prizes)" : ""));
	}

	private JPanel buildHistoryPanel()
	{
		final JPanel panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setBackground(ColorScheme.DARK_GRAY_COLOR);

		final JLabel title = new JLabel("Giveaway history");
		title.setForeground(ColorScheme.BRAND_ORANGE);
		title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
		historySummaryLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);

		historyList.setLayout(new BoxLayout(historyList, BoxLayout.Y_AXIS));
		historyList.setBackground(ColorScheme.DARK_GRAY_COLOR);

		clearHistoryButton.setToolTipText("Clear this list. winners.csv keeps every winner.");
		clearHistoryButton.addActionListener(event -> confirmClearHistory());
		clearHistoryButton.setEnabled(false);

		openFolderItem.setToolTipText("Open the folder with winners.csv and the custom sounds folder");
		openFolderItem.addActionListener(event -> plugin.openFolder());
		deleteAllItem.setToolTipText("Permanently delete winners.csv and every saved winner");
		deleteAllItem.setForeground(new Color(230, 70, 70));
		deleteAllItem.addActionListener(event -> confirmDeleteAll());
		deleteAllItem.setEnabled(false);
		moreMenu.add(openFolderItem);
		moreMenu.addSeparator();
		moreMenu.add(deleteAllItem);
		moreButton.setToolTipText("Open folder, delete all winner records");
		moreButton.addActionListener(event -> moreMenu.show(moreButton, 0, moreButton.getHeight()));

		final JPanel buttons = new JPanel(new GridLayout(1, 2, 6, 0));
		buttons.setBackground(ColorScheme.DARK_GRAY_COLOR);
		buttons.add(clearHistoryButton);
		buttons.add(moreButton);

		addRow(panel, title);
		panel.add(Box.createVerticalStrut(4));
		addRow(panel, historySummaryLabel);
		panel.add(Box.createVerticalStrut(8));
		addRow(panel, buttons);
		panel.add(Box.createVerticalStrut(8));
		addRow(panel, historyList);
		return panel;
	}

	private void confirmClearHistory()
	{
		final int choice = JOptionPane.showConfirmDialog(this,
			"Clear the " + history.getWins().size() + " winners from this list?\n"
				+ "They stay in winners.csv and in the all-time totals.",
			"Clear giveaway list", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
		if (choice == JOptionPane.YES_OPTION)
		{
			plugin.clearHistoryList();
		}
	}

	private void confirmDeleteAll()
	{
		final String typed = JOptionPane.showInputDialog(this,
			"This permanently deletes winners.csv and all " + history.getAllTimeCount() + " recorded winners.\n"
				+ "It cannot be undone.\n\n"
				+ "Type DELETE to confirm.",
			"Delete all winner records", JOptionPane.WARNING_MESSAGE);
		if (typed == null)
		{
			return;
		}

		if (!"DELETE".equals(typed.trim()))
		{
			JOptionPane.showMessageDialog(this, "Nothing was deleted.", "Delete all winner records",
				JOptionPane.INFORMATION_MESSAGE);
			return;
		}

		plugin.deleteAllRecords();
	}

	void refreshHistory()
	{
		historyList.removeAll();
		if (!history.isLoaded())
		{
			historySummaryLabel.setText("Loading...");
			clearHistoryButton.setEnabled(false);
			deleteAllItem.setEnabled(false);
			return;
		}

		final List<GiveawayWin> wins = history.getWins();
		historySummaryLabel.setText("<html>This list: " + describeTotal(wins.size(), history.getListGeValue())
			+ "<br>All time: " + describeTotal(history.getAllTimeCount(), history.getAllTimeGeValue()) + "</html>");
		clearHistoryButton.setEnabled(!wins.isEmpty());
		deleteAllItem.setEnabled(history.getAllTimeCount() > 0 || !wins.isEmpty());

		final int baseRows = config.historyRowsShown();
		if (historyRowsShown < baseRows)
		{
			historyRowsShown = baseRows;
		}
		final int shown = Math.min(Math.min(historyRowsShown, MAX_HISTORY_ROWS), wins.size());
		for (int i = 0; i < shown; i++)
		{
			addRow(historyList, buildHistoryRow(wins.get(wins.size() - 1 - i)));
			historyList.add(Box.createVerticalStrut(4));
		}

		final boolean canShowMore = wins.size() > shown && shown < MAX_HISTORY_ROWS;
		final boolean canShowLess = shown > baseRows;
		if (canShowMore || canShowLess)
		{
			final JPanel paging = new JPanel(new GridLayout(1, 0, 6, 0));
			paging.setBackground(ColorScheme.DARK_GRAY_COLOR);
			if (canShowMore)
			{
				final JButton showMore = new JButton("Show more");
				showMore.setToolTipText((wins.size() - shown) + " older winners in this list");
				showMore.addActionListener(event ->
				{
					historyRowsShown = shown + baseRows;
					refreshHistory();
				});
				paging.add(showMore);
			}
			if (canShowLess)
			{
				final JButton showLess = new JButton("Show less");
				showLess.addActionListener(event -> resetHistoryRows());
				paging.add(showLess);
			}
			addRow(historyList, paging);
			historyList.add(Box.createVerticalStrut(4));
		}

		if (wins.size() > shown)
		{
			final JLabel more = new JLabel("Showing the latest " + shown + " of " + wins.size() + ". winners.csv has all.");
			more.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			more.setFont(FontManager.getRunescapeSmallFont());
			addRow(historyList, more);
		}

		historyList.revalidate();
		historyList.repaint();
	}

	/** Back to the "Winners shown" setting, e.g. after it changes or on "Show less". */
	void resetHistoryRows()
	{
		historyRowsShown = config.historyRowsShown();
		refreshHistory();
	}

	private static String describeTotal(int count, long geValue)
	{
		return count + (count == 1 ? " prize, " : " prizes, ") + QuantityFormatter.quantityToStackSize(geValue) + " gp";
	}

	private JPanel buildHistoryRow(GiveawayWin win)
	{
		final JPanel row = new JPanel(new BorderLayout(8, 0));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

		final JLabel icon = new JLabel();
		icon.setPreferredSize(new Dimension(36, 32));
		icon.setHorizontalAlignment(SwingConstants.CENTER);
		final AsyncBufferedImage image = itemManager.getImage(win.getItemId(), win.getQuantity(), win.getQuantity() > 1);
		if (image != null)
		{
			image.addTo(icon);
		}

		final JLabel name = new JLabel(win.getItemName()
			+ (win.getQuantity() > 1 ? " x" + NUMBER_FORMAT.format(win.getQuantity()) : ""));
		name.setForeground(ColorScheme.TEXT_COLOR);

		final JLabel value = new JLabel(QuantityFormatter.quantityToStackSize(win.getGeValue()) + " gp"
			+ (win.getWinner() != null ? " - " + win.getWinner() : ""));
		value.setForeground(ColorScheme.GRAND_EXCHANGE_PRICE);
		value.setFont(FontManager.getRunescapeSmallFont());

		final JLabel time = new JLabel(ROW_TIME.format(Instant.ofEpochMilli(win.getTimestamp()).atZone(ZoneId.systemDefault())));
		time.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		time.setFont(FontManager.getRunescapeSmallFont());

		final JPanel text = new JPanel(new GridLayout(3, 1));
		text.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		text.add(name);
		text.add(value);
		text.add(time);

		row.add(icon, BorderLayout.WEST);
		row.add(text, BorderLayout.CENTER);
		row.setToolTipText(win.getItemName() + " x" + NUMBER_FORMAT.format(win.getQuantity()) + ", "
			+ NUMBER_FORMAT.format(win.getGeValue()) + " gp (GE)"
			+ (config.showHighAlch() ? ", " + NUMBER_FORMAT.format(win.getHaValue()) + " gp (HA)" : "")
			+ (win.getRollsUsed() > 0 ? ", rolls used: " + win.getRollsUsed() : ""));
		return row;
	}

	void showIdle(int poolSize)
	{
		statusLabel.setText("Ready");
		poolLabel.setText(poolSize > 0 ? poolSize + " prizes in the last selection" : "Open your bank and start a selection");
		prizeNameLabel.setText("No prize selected");
		shownPrize = null;
		prizeValueLabel.setText(" ");
		iconLabel.setIcon(null);
		startButton.setEnabled(true);
		setAcceptEnabled(false);
		acceptStatusLabel.setText(" ");
	}

	void showNoItems()
	{
		statusLabel.setText("No eligible items");
		poolLabel.setText("Check the plugin filters or open your bank");
		prizeNameLabel.setText("No prize selected");
		shownPrize = null;
		prizeValueLabel.setText(" ");
		iconLabel.setIcon(null);
		startButton.setEnabled(true);
		setAcceptEnabled(false);
		acceptStatusLabel.setText(" ");
	}

	void showSpinning(int poolSize)
	{
		statusLabel.setText("Selecting");
		poolLabel.setText(poolSize + " eligible prizes");
		startButton.setEnabled(false);
		setAcceptEnabled(false);
		acceptStatusLabel.setText(" ");
	}

	void showCurrent(GiveawayPrize prize, int poolSize)
	{
		statusLabel.setText("Selecting");
		poolLabel.setText(poolSize + " eligible prizes");
		setPrize(prize);
	}

	void showWinner(GiveawayPrize prize, int poolSize)
	{
		statusLabel.setText("Winner");
		poolLabel.setText(poolSize + " eligible prizes");
		setPrize(prize);
		startButton.setEnabled(true);
		setAcceptEnabled(true);
		acceptStatusLabel.setText(" ");
	}

	void showAccepted(GiveawayWin win)
	{
		setAcceptEnabled(false);
		winnerField.setText("");
		acceptStatusLabel.setText(win.getWinner() != null ? "Saved - won by " + win.getWinner() : "Saved to history");
	}

	private void setAcceptEnabled(boolean enabled)
	{
		acceptButton.setEnabled(enabled);
		winnerField.setEnabled(enabled);
	}

	private void setPrize(GiveawayPrize prize)
	{
		if (prize == null)
		{
			return;
		}

		final AsyncBufferedImage image = itemManager.getImage(prize.getItemId(), prize.getQuantity(), false);
		if (image != null)
		{
			image.addTo(iconLabel);
		}
		prizeNameLabel.setText(prize.getName());
		shownPrize = prize;
		showPrizeValue();
	}

	private void showPrizeValue()
	{
		if (shownPrize == null)
		{
			prizeValueLabel.setText(" ");
			return;
		}

		prizeValueLabel.setText("GE: " + NUMBER_FORMAT.format(shownPrize.getGeValue()) + " gp"
			+ (config.showHighAlch() ? " | HA: " + NUMBER_FORMAT.format(shownPrize.getHaValue()) + " gp" : ""));
	}

	/** Redraws values after a display setting changes. */
	void refreshValues()
	{
		showPrizeValue();
		refreshHistory();
	}

	/**
	 * Adds a full-width, left-aligned row to a vertical BoxLayout panel. Height isn't capped: the panel
	 * sits at the top of a scroll pane, so rows always get their preferred height, which can change
	 * (the history list grows as winners are added).
	 */
	private static void addRow(JPanel parent, JComponent component)
	{
		component.setAlignmentX(LEFT_ALIGNMENT);
		component.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
		parent.add(component);
	}
}
