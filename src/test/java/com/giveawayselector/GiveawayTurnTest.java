package com.giveawayselector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class GiveawayTurnTest
{
	private static GiveawayPrize prize(int id)
	{
		return new GiveawayPrize(id, 1, "Item " + id, 100L, 50);
	}

	@Test
	public void rolledPrizesAreSkippedAndRollsRunOut()
	{
		final GiveawayPrize a = prize(1);
		final GiveawayPrize b = prize(2);
		final GiveawayPrize c = prize(3);
		final GiveawayTurn turn = new GiveawayTurn(Arrays.asList(a, b, c), 2);

		turn.recordRolled(b);
		assertEquals(1, turn.getRollsUsed());
		assertEquals(Arrays.asList(a, c), turn.remainingItems());
		assertTrue(turn.canLetItRide());

		turn.useExtraRoll();
		turn.recordRolled(a);
		assertEquals(Arrays.asList(c), turn.remainingItems());
		assertEquals(1, turn.getRollsLeft());

		turn.useExtraRoll();
		turn.recordRolled(c);
		assertEquals(3, turn.getRollsUsed());
		assertEquals(0, turn.getRollsLeft());
		assertFalse(turn.canLetItRide());
	}

	@Test
	public void identicalStacksAreSeparatePrizes()
	{
		final GiveawayPrize first = prize(995);
		final GiveawayPrize second = prize(995);
		final GiveawayTurn turn = new GiveawayTurn(Arrays.asList(first, second), 3);

		turn.recordRolled(first);
		final List<GiveawayPrize> remaining = turn.remainingItems();
		assertEquals(1, remaining.size());
		assertTrue(remaining.get(0) == second);
	}

	@Test
	public void noRidingOnceEveryPrizeWasRolledOrAccepted()
	{
		final GiveawayPrize only = prize(1);
		final GiveawayTurn single = new GiveawayTurn(Arrays.asList(only), 3);
		single.recordRolled(only);
		assertFalse(single.canLetItRide());

		final GiveawayTurn accepted = new GiveawayTurn(Arrays.asList(prize(1), prize(2)), 3);
		accepted.recordRolled(prize(1));
		accepted.markAccepted();
		assertFalse(accepted.canLetItRide());
	}

	@Test
	public void zeroRollsMeansNoRiding()
	{
		final GiveawayTurn turn = new GiveawayTurn(Arrays.asList(prize(1), prize(2)), 0);
		assertFalse(turn.canLetItRide());
		assertEquals(1, turn.getRollsUsed());
	}
}
