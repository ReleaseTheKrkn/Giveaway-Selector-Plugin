package com.giveawayselector;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.inject.Inject;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

class GiveawayBankHighlightOverlay extends WidgetItemOverlay
{
	private static final Color SPINNING_FILL = new Color(255, 180, 0, 45);
	private static final Color SPINNING_BORDER = new Color(255, 214, 91, 230);
	private static final Color WINNER_FILL = new Color(83, 222, 118, 55);
	private static final Color WINNER_BORDER = new Color(99, 255, 133, 235);

	private final GiveawaySelectorPlugin plugin;
	private final GiveawaySelectorConfig config;

	@Inject
	GiveawayBankHighlightOverlay(GiveawaySelectorPlugin plugin, GiveawaySelectorConfig config)
	{
		this.plugin = plugin;
		this.config = config;
		showOnBank();
	}

	@Override
	public void renderItemOverlay(Graphics2D graphics, int itemId, WidgetItem widgetItem)
	{
		if (!config.highlightBankItem())
		{
			return;
		}

		final GiveawayPrize prize = plugin.getCurrentPrize();
		if (prize == null || !plugin.isOverlayVisible() || itemId != prize.getItemId())
		{
			return;
		}

		final Rectangle bounds = widgetItem.getCanvasBounds();
		final boolean winner = plugin.getSpinState() == GiveawaySelectorPlugin.SpinState.FINISHED;
		graphics.setColor(winner ? WINNER_FILL : SPINNING_FILL);
		graphics.fillRoundRect(bounds.x - 2, bounds.y - 2, bounds.width + 4, bounds.height + 4, 7, 7);
		graphics.setStroke(new BasicStroke(winner ? 3f : 2f));
		graphics.setColor(winner ? WINNER_BORDER : SPINNING_BORDER);
		graphics.drawRoundRect(bounds.x - 2, bounds.y - 2, bounds.width + 4, bounds.height + 4, 7, 7);
	}
}
