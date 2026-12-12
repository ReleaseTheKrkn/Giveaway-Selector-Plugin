package com.giveawayselector;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One accepted giveaway winner, as saved to the history file.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
class GiveawayWin
{
	/** When the win was accepted, in epoch milliseconds. */
	private long timestamp;
	private int itemId;
	private String itemName;
	private int quantity;
	/** GE value of the whole stack when the win was accepted. */
	private long geValue;
	/** High alchemy value of the whole stack when the win was accepted. */
	private long haValue;
	/** Winner's name as typed by the user, or null if left blank. */
	private String winner;
	/** Total rolls in the winner's turn, counting the first; 0 if unknown (older records). */
	private int rollsUsed;
}
