package com.giveawayselector;

import lombok.Getter;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(GiveawaySelectorConfig.GROUP)
public interface GiveawaySelectorConfig extends Config
{
	String GROUP = "giveaway-spinner";

	@ConfigSection(
		name = "Prize options",
		description = "Controls which bank items can be selected.",
		position = 0
	)
	String prizePoolSection = "prizePool";

	@ConfigSection(
		name = "Display",
		description = "Controls giveaway overlay and highlight visibility.",
		position = 1
	)
	String displaySection = "display";

	@ConfigSection(
		name = "Placement",
		description = "Controls where the overlay appears.",
		position = 2
	)
	String placementSection = "placement";

	@ConfigSection(
		name = "Inactivity",
		description = "Controls when the finished overlay is hidden.",
		position = 3
	)
	String cleanupSection = "cleanup";

	@ConfigSection(
		name = "Sounds",
		description = "Controls sound volume and which prize sound plays for each value.",
		position = 4
	)
	String soundSection = "sounds";

	enum PrizeScope
	{
		SELECTED_BANK_VIEW("Current tab"),
		ENTIRE_BANK("Entire bank");

		private final String name;

		PrizeScope(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum SpinLength
	{
		SHORT("Short", 22, 34, 260, 360),
		NORMAL("Normal", 30, 46, 360, 480),
		LONG("Long", 42, 60, 430, 560);

		private final String name;
		@Getter
		private final int minSteps;
		@Getter
		private final int maxSteps;
		@Getter
		private final int minSlowdownMs;
		@Getter
		private final int maxSlowdownMs;

		SpinLength(String name, int minSteps, int maxSteps, int minSlowdownMs, int maxSlowdownMs)
		{
			this.name = name;
			this.minSteps = minSteps;
			this.maxSteps = maxSteps;
			this.minSlowdownMs = minSlowdownMs;
			this.maxSlowdownMs = maxSlowdownMs;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum OverlayAnchor
	{
		TOP_LEFT("Top left"),
		TOP_CENTER("Top center"),
		TOP_RIGHT("Top right"),
		CENTER("Center"),
		ABOVE_CHATBOX("Above chatbox"),
		INSIDE_CHATBOX("Inside chatbox");

		private final String name;

		OverlayAnchor(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	/** Bump when the rules notice changes, so users see and accept the new wording. */
	int RULES_NOTICE_VERSION = 1;

	@ConfigItem(
		keyName = "acceptedRulesNotice",
		name = "",
		description = "Version of the no-gambling notice the user accepted",
		hidden = true
	)
	default int acceptedRulesNotice()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "prizeScope",
		name = "Prize selection",
		description = "Choose whether selections use the current bank tab/search view or the entire bank",
		position = 0,
		section = prizePoolSection
	)
	default PrizeScope prizeScope()
	{
		return PrizeScope.SELECTED_BANK_VIEW;
	}

	@ConfigItem(
		keyName = "tradeableOnly",
		name = "Tradeable items only",
		description = "Only include items that can be traded on the Grand Exchange",
		position = 1,
		section = prizePoolSection
	)
	default boolean tradeableOnly()
	{
		return true;
	}

	@Range(min = 0, max = 2_147_000_000)
	@ConfigItem(
		keyName = "minimumGeValue",
		name = "Minimum GE value",
		description = "Only include bank stacks worth at least this many coins",
		position = 2,
		section = prizePoolSection
	)
	default int minimumGeValue()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "spinLength",
		name = "Spin length",
		description = "How long the selection animation runs: Short is about 3-8 seconds, Normal 5-12, Long 8-18."
			+ " Only the animation changes; every item always has the same chance to win.",
		position = 3,
		section = prizePoolSection
	)
	default SpinLength spinLength()
	{
		return SpinLength.NORMAL;
	}

	@Range(min = 0, max = 10)
	@ConfigItem(
		keyName = "rollsPerWinner",
		name = "Rolls per winner",
		description = "How many times a winner can press \"Let it ride!\" to roll again before they must take"
			+ " the prize. Each roll skips prizes already rolled that turn. 0 hides the button.",
		position = 4,
		section = prizePoolSection
	)
	default int rollsPerWinner()
	{
		return 3;
	}

	@ConfigItem(
		keyName = "showSpinnerOverlay",
		name = "Show item overlay",
		description = "Show the item overlay while selecting and after a prize is selected",
		position = 0,
		section = displaySection
	)
	default boolean showItemOverlay()
	{
		return true;
	}

	@ConfigItem(
		keyName = "highlightBankItem",
		name = "Highlight bank item",
		description = "Draw a square around the currently selected bank item",
		position = 1,
		section = displaySection
	)
	default boolean highlightBankItem()
	{
		return true;
	}

	@ConfigItem(
		keyName = "keepWinnerOverlay",
		name = "Keep winner overlay",
		description = "Keep the item overlay visible after the selection finishes",
		position = 2,
		section = displaySection
	)
	default boolean keepWinnerOverlay()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showHighAlch",
		name = "Show high alch value",
		description = "Show the high alchemy value next to the GE value in the overlay and side panel."
			+ " The winners.csv file always includes it.",
		position = 3,
		section = displaySection
	)
	default boolean showHighAlch()
	{
		return true;
	}

	@Range(min = 1, max = 100)
	@ConfigItem(
		keyName = "historyRowsShown",
		name = "Winners shown",
		description = "How many recent winners the side panel shows at first. \"Show more\" reveals more;"
			+ " winners.csv always has every winner.",
		position = 4,
		section = displaySection
	)
	default int historyRowsShown()
	{
		return 10;
	}

	@Range(min = 0, max = 3600)
	@Units(Units.SECONDS)
	@ConfigItem(
		keyName = "idleTimeout",
		name = "Idle timeout",
		description = "Hide the finished overlay after this many seconds. Set to 0 to keep it until cleared.",
		position = 0,
		section = cleanupSection
	)
	default int idleTimeout()
	{
		return 10;
	}

	@ConfigItem(
		keyName = "overlayAnchor",
		name = "Overlay position",
		description = "Choose the landmark used to place the item overlay before offsets are applied",
		position = 0,
		section = placementSection
	)
	default OverlayAnchor overlayAnchor()
	{
		return OverlayAnchor.TOP_LEFT;
	}

	@Range(min = -2000, max = 2000)
	@ConfigItem(
		keyName = "overlayXOffset",
		name = "Position X offset",
		description = "Move the item overlay left or right from its position",
		position = 1,
		section = placementSection
	)
	default int overlayXOffset()
	{
		return 0;
	}

	@Range(min = -2000, max = 2000)
	@ConfigItem(
		keyName = "overlayYOffset",
		name = "Position Y offset",
		description = "Move the item overlay up or down from its position",
		position = 2,
		section = placementSection
	)
	default int overlayYOffset()
	{
		return 0;
	}

	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "soundVolume",
		name = "Volume",
		description = "Volume of the scrolling and prize sounds. Set to 0 to mute.",
		position = 0,
		section = soundSection
	)
	default int soundVolume()
	{
		return 70;
	}

	@ConfigItem(
		keyName = "customSounds",
		name = "Use custom sounds",
		description = "Play your own WAV files from .runelite/giveaway-selector/sounds instead of the in-game sounds."
			+ " Name them scrolling.wav, really_bad_prize.wav, bad_prize.wav, prize.wav and rare_prize.wav."
			+ " Any file that is missing uses the in-game sound. Turn this off and on again to reload changed files.",
		position = 1,
		section = soundSection
	)
	default boolean customSounds()
	{
		return false;
	}

	@Range(min = 0, max = 2_147_000_000)
	@ConfigItem(
		keyName = "badPrizeThreshold",
		name = "Bad prize from",
		description = "Prizes worth less than this (GE stack value) play the 'really bad prize' sound;"
			+ " prizes worth at least this play the 'bad prize' sound",
		position = 2,
		section = soundSection
	)
	default int badPrizeThreshold()
	{
		return 50_000;
	}

	@Range(min = 0, max = 2_147_000_000)
	@ConfigItem(
		keyName = "prizeThreshold",
		name = "Good prize from",
		description = "Prizes worth at least this (GE stack value) play the normal prize sound",
		position = 3,
		section = soundSection
	)
	default int prizeThreshold()
	{
		return 1_000_000;
	}

	@Range(min = 0, max = 2_147_000_000)
	@ConfigItem(
		keyName = "rarePrizeThreshold",
		name = "Rare prize from",
		description = "Prizes worth at least this (GE stack value) play the rare prize sound",
		position = 4,
		section = soundSection
	)
	default int rarePrizeThreshold()
	{
		return 25_000_000;
	}
}
