package com.giveawayselector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.Random;
import org.junit.Test;

public class GiveawaySpinPlanTest
{
	@Test
	public void animationAlwaysLandsOnTheDrawnWinner()
	{
		final Random random = new Random(1);
		for (int poolSize : new int[]{1, 2, 7, 40, 800})
		{
			for (GiveawaySelectorConfig.SpinLength length : GiveawaySelectorConfig.SpinLength.values())
			{
				for (int i = 0; i < 2000; i++)
				{
					final GiveawaySpinPlan plan = GiveawaySpinPlan.create(random, poolSize, length);
					// Replay the animation the way the plugin does: one item per step
					int index = plan.getStartIndex();
					for (int step = 0; step < plan.getSteps(); step++)
					{
						index++;
					}
					assertEquals(plan.getWinnerIndex(), index % poolSize);
				}
			}
		}
	}

	@Test
	public void everyItemHasTheSameChance()
	{
		final int poolSize = 40;
		final int spins = 400_000;
		final int[] wins = new int[poolSize];
		final Random random = new Random(12345);
		for (int i = 0; i < spins; i++)
		{
			final GiveawaySelectorConfig.SpinLength length = GiveawaySelectorConfig.SpinLength.values()[i % 3];
			wins[GiveawaySpinPlan.create(random, poolSize, length).getWinnerIndex()]++;
		}

		// Chi-squared goodness of fit: with 39 degrees of freedom, a fair draw stays below 80
		// (p = 0.0001); a biased one blows far past it
		final double expected = (double) spins / poolSize;
		double chiSquared = 0;
		for (int count : wins)
		{
			chiSquared += (count - expected) * (count - expected) / expected;
		}
		assertTrue("chi-squared " + chiSquared, chiSquared < 80);
	}

	@Test
	public void spinLengthsStayWithinTheirTimeWindows()
	{
		assertDurations(GiveawaySelectorConfig.SpinLength.SHORT, 2_500, 8_500);
		assertDurations(GiveawaySelectorConfig.SpinLength.NORMAL, 4_500, 13_000);
		assertDurations(GiveawaySelectorConfig.SpinLength.LONG, 7_000, 19_000);
	}

	private static void assertDurations(GiveawaySelectorConfig.SpinLength length, int minMs, int maxMs)
	{
		final Random random = new Random(7);
		for (int i = 0; i < 20_000; i++)
		{
			final int duration = GiveawaySpinPlan.create(random, 100, length).totalDurationMs();
			assertTrue(length + " spin took " + duration + "ms", duration >= minMs && duration <= maxMs);
		}
	}
}
