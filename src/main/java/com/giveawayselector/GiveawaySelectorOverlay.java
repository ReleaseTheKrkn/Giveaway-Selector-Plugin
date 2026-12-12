package com.giveawayselector;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.image.BufferedImage;
import java.text.NumberFormat;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.AsyncBufferedImage;

class GiveawaySelectorOverlay extends Overlay
{
	private static final NumberFormat NUMBER_FORMAT = NumberFormat.getIntegerInstance();
	private static final int WIDTH = 296;
	private static final int HEIGHT = 86;
	private static final int ICON_SIZE = 38;
	private static final int SAFE_PADDING = 8;
	private static final int TEXT_GAP = 28;
	private static final int COMPACT_TEXT_GAP = 14;

	private final Client client;
	private final ItemManager itemManager;
	private final GiveawaySelectorPlugin plugin;
	private final GiveawaySelectorConfig config;

	@Inject
	GiveawaySelectorOverlay(Client client, ItemManager itemManager, GiveawaySelectorPlugin plugin, GiveawaySelectorConfig config)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		setPriority(PRIORITY_HIGH);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showItemOverlay())
		{
			return null;
		}

		final GiveawayPrize prize = plugin.getCurrentPrize();
		if (prize == null || !plugin.isOverlayVisible() || plugin.getSpinState() == GiveawaySelectorPlugin.SpinState.IDLE)
		{
			return null;
		}

		if (!config.keepWinnerOverlay() && plugin.getSpinState() == GiveawaySelectorPlugin.SpinState.FINISHED)
		{
			return null;
		}

		final Dimension canvas = getOverlayCanvasSize();
		final int availableWidth = Math.max(1, canvas.width - SAFE_PADDING * 2);
		final int availableHeight = Math.max(1, canvas.height - SAFE_PADDING * 2);
		final int width = Math.min(WIDTH, availableWidth);
		final int height = Math.min(HEIGHT, availableHeight);
		final Rectangle anchorBounds = getAnchorBounds(canvas, width, height);
		final int x = clamp(anchorBounds.x + config.overlayXOffset(), SAFE_PADDING, Math.max(SAFE_PADDING, canvas.width - width - SAFE_PADDING));
		final int y = clamp(anchorBounds.y + config.overlayYOffset(), SAFE_PADDING, Math.max(SAFE_PADDING, canvas.height - height - SAFE_PADDING));
		final boolean compact = width < 220;

		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_GASP);
		graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
		graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		graphics.setColor(new Color(16, 16, 18, 218));
		graphics.fillRect(x, y, width, height);
		graphics.setColor(new Color(230, 184, 72, 230));
		graphics.drawRect(x, y, width, height);

		final int iconSize = compact ? 30 : ICON_SIZE;
		final int iconX = compact ? x + 14 : x + 18;
		final int iconY = compact ? y + 25 : y + 24;
		final int iconOuterPadding = Math.max(5, iconSize / 6);
		final int textX = iconX + iconSize + iconOuterPadding + (compact ? COMPACT_TEXT_GAP : TEXT_GAP);
		final int textWidth = Math.max(24, x + width - textX - 10);
		drawWheel(graphics, iconX, iconY, iconSize, prize);
		drawText(graphics, textX, y + 22, textWidth, compact, prize);
		return null;
	}

	private Rectangle getAnchorBounds(Dimension canvas, int width, int height)
	{
		switch (config.overlayAnchor())
		{
			case TOP_CENTER:
				return new Rectangle((canvas.width - width) / 2, SAFE_PADDING, width, height);
			case TOP_RIGHT:
				return new Rectangle(canvas.width - width - SAFE_PADDING, SAFE_PADDING, width, height);
			case CENTER:
				return new Rectangle((canvas.width - width) / 2, (canvas.height - height) / 2, width, height);
			case ABOVE_CHATBOX:
				return getChatboxAnchor(width, height, false);
			case INSIDE_CHATBOX:
				return getChatboxAnchor(width, height, true);
			case TOP_LEFT:
			default:
				return new Rectangle(SAFE_PADDING, SAFE_PADDING, width, height);
		}
	}

	private Dimension getOverlayCanvasSize()
	{
		if (client.isStretchedEnabled())
		{
			return client.getRealDimensions();
		}

		return client.getCanvas().getSize();
	}

	private Rectangle getChatboxAnchor(int width, int height, boolean inside)
	{
		final Widget chatbox = client.getWidget(InterfaceID.Chatbox.CHATAREA);
		if (chatbox == null || chatbox.isHidden())
		{
			return new Rectangle(SAFE_PADDING, SAFE_PADDING, width, height);
		}

		final Rectangle bounds = chatbox.getBounds();
		final int x = bounds.x + Math.max(0, (bounds.width - width) / 2);
		final int y = inside ? bounds.y + SAFE_PADDING : bounds.y - height - SAFE_PADDING;
		return new Rectangle(x, y, width, height);
	}

	private void drawWheel(Graphics2D graphics, int x, int y, int iconSize, GiveawayPrize prize)
	{
		final int outerPadding = Math.max(5, iconSize / 6);
		final boolean winner = plugin.getSpinState() == GiveawaySelectorPlugin.SpinState.FINISHED;

		final Stroke oldStroke = graphics.getStroke();
		graphics.setStroke(new BasicStroke(2f));
		graphics.setColor(winner ? new Color(99, 255, 133) : new Color(255, 214, 91));
		graphics.drawRect(x - outerPadding, y - outerPadding, iconSize + outerPadding * 2, iconSize + outerPadding * 2);
		graphics.setStroke(oldStroke);

		final AsyncBufferedImage image = itemManager.getImage(prize.getItemId(), prize.getQuantity(), false);
		if (image != null)
		{
			final BufferedImage bufferedImage = image;
			graphics.drawImage(bufferedImage, x, y, iconSize, iconSize, null);
		}
	}

	private void drawText(Graphics2D graphics, int x, int y, int maxWidth, boolean compact, GiveawayPrize prize)
	{
		final boolean winner = plugin.getSpinState() == GiveawaySelectorPlugin.SpinState.FINISHED;
		graphics.setFont(graphics.getFont().deriveFont(Font.BOLD, compact ? 14f : 16f));
		graphics.setColor(winner ? new Color(99, 255, 133) : new Color(255, 214, 91));
		drawClippedString(graphics, winner ? resultTitle() : "Selecting prize", x, y, maxWidth);

		graphics.setFont(graphics.getFont().deriveFont(Font.BOLD, compact ? 13f : 14f));
		graphics.setColor(Color.WHITE);
		drawClippedString(graphics, prize.getName(), x, y + 22, maxWidth);

		graphics.setFont(graphics.getFont().deriveFont(Font.PLAIN, compact ? 12f : 13f));
		graphics.setColor(new Color(210, 210, 210));
		final String value = "GE: " + NUMBER_FORMAT.format(prize.getGeValue()) + " gp"
			+ (config.showHighAlch() ? " | HA: " + NUMBER_FORMAT.format(prize.getHaValue()) + " gp" : "");
		drawClippedString(graphics, value, x, y + 42, maxWidth);
	}

	private String resultTitle()
	{
		if (plugin.isTurnAccepted())
		{
			return "Prize accepted";
		}
		if (plugin.getTurnExtraRolls() <= 0)
		{
			return "Prize selected";
		}
		if (!plugin.isTurnCanRide())
		{
			return "Final prize!";
		}
		final int left = plugin.getTurnRollsLeft();
		return "Prize selected - " + left + (left == 1 ? " roll left" : " rolls left");
	}

	private static void drawClippedString(Graphics2D graphics, String text, int x, int y, int maxWidth)
	{
		final FontMetrics metrics = graphics.getFontMetrics();
		if (metrics.stringWidth(text) <= maxWidth)
		{
			graphics.drawString(text, x, y);
			return;
		}

		String clipped = text;
		while (clipped.length() > 1 && metrics.stringWidth(clipped + "...") > maxWidth)
		{
			clipped = clipped.substring(0, clipped.length() - 1);
		}
		graphics.drawString(clipped + "...", x, y);
	}

	private static int clamp(int value, int min, int max)
	{
		return Math.max(min, Math.min(max, value));
	}
}
