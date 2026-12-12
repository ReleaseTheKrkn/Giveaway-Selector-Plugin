package com.giveawayselector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * One winner's turn: the first "Roll it" plus up to {@link #getExtraRolls()} "Let it ride!" rolls.
 * Every roll draws from the items captured when the turn started, skipping prizes already rolled
 * this turn, so each "Let it ride!" shows something new.
 */
final class GiveawayTurn
{
	private final List<GiveawayPrize> items;
	private final int extraRolls;
	/** Prizes already landed on this turn, by identity (each bank stack is its own prize object). */
	private final Set<GiveawayPrize> rolled = Collections.newSetFromMap(new IdentityHashMap<>());
	private int extraRollsUsed;
	private boolean accepted;

	GiveawayTurn(List<GiveawayPrize> items, int extraRolls)
	{
		this.items = new ArrayList<>(items);
		this.extraRolls = Math.max(0, extraRolls);
	}

	/** How many "Let it ride!" rolls this turn allows. */
	int getExtraRolls()
	{
		return extraRolls;
	}

	int getRollsLeft()
	{
		return extraRolls - extraRollsUsed;
	}

	/** Total rolls so far, counting the first "Roll it". */
	int getRollsUsed()
	{
		return 1 + extraRollsUsed;
	}

	boolean isAccepted()
	{
		return accepted;
	}

	void markAccepted()
	{
		accepted = true;
	}

	/** Items that can still come up this turn, in bank order. */
	List<GiveawayPrize> remainingItems()
	{
		final List<GiveawayPrize> remaining = new ArrayList<>(items.size());
		for (GiveawayPrize item : items)
		{
			if (!rolled.contains(item))
			{
				remaining.add(item);
			}
		}
		return remaining;
	}

	void recordRolled(GiveawayPrize prize)
	{
		rolled.add(prize);
	}

	boolean canLetItRide()
	{
		return !accepted && getRollsLeft() > 0 && rolled.size() < items.size();
	}

	/** Uses up one "Let it ride!" roll. Only call when {@link #canLetItRide()} is true. */
	void useExtraRoll()
	{
		if (!canLetItRide())
		{
			throw new IllegalStateException("no rolls left");
		}
		extraRollsUsed++;
	}
}
