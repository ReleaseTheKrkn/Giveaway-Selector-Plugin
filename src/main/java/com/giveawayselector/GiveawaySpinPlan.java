package com.giveawayselector;

import java.util.Random;
import lombok.Getter;

/**
 * Decides the winner of a spin and how the spin animation runs.
 * <p>
 * Fairness: the winner is drawn first, uniformly from the pool, and nothing about the animation
 * affects it. The animation is then planned backwards so that it lands on that winner: it starts
 * {@code steps} items before the winner and moves one item per step.
 */
@Getter
final class GiveawaySpinPlan
{
	private static final int MIN_BASE_DELAY_MS = 70;
	private static final int MAX_BASE_DELAY_MS = 95;
	private static final double MIN_SLOWDOWN_EXPONENT = 1.8;
	private static final double MAX_SLOWDOWN_EXPONENT = 3.2;

	/** Index of the winning item in the pool. */
	private final int winnerIndex;
	/** Index of the item the animation starts on. */
	private final int startIndex;
	/** How many items the animation moves through before stopping on the winner. */
	private final int steps;
	/** Delay between items at full speed. */
	private final int baseDelayMs;
	/** Extra delay added by the end of the spin as it slows down. */
	private final int slowdownDelayMs;
	/** Shape of the slowdown: higher values stay fast for longer, then brake harder. */
	private final double slowdownExponent;

	private GiveawaySpinPlan(int winnerIndex, int startIndex, int steps, int baseDelayMs, int slowdownDelayMs,
		double slowdownExponent)
	{
		this.winnerIndex = winnerIndex;
		this.startIndex = startIndex;
		this.steps = steps;
		this.baseDelayMs = baseDelayMs;
		this.slowdownDelayMs = slowdownDelayMs;
		this.slowdownExponent = slowdownExponent;
	}

	static GiveawaySpinPlan create(Random random, int poolSize, GiveawaySelectorConfig.SpinLength length)
	{
		if (poolSize <= 0)
		{
			throw new IllegalArgumentException("poolSize must be positive");
		}

		// The winner: every item in the pool has exactly the same chance
		final int winner = random.nextInt(poolSize);

		// The show: varied every spin, and has no effect on who wins
		final int steps = between(random, length.getMinSteps(), length.getMaxSteps());
		final int baseDelay = between(random, MIN_BASE_DELAY_MS, MAX_BASE_DELAY_MS);
		final int slowdownDelay = between(random, length.getMinSlowdownMs(), length.getMaxSlowdownMs());
		final double exponent = MIN_SLOWDOWN_EXPONENT + random.nextDouble() * (MAX_SLOWDOWN_EXPONENT - MIN_SLOWDOWN_EXPONENT);
		final int start = Math.floorMod(winner - steps, poolSize);

		return new GiveawaySpinPlan(winner, start, steps, baseDelay, slowdownDelay, exponent);
	}

	/**
	 * Delay before the next move, after {@code stepsDone} moves. The delay after the last move is
	 * the pause before the winner is announced.
	 */
	int delayAfter(int stepsDone)
	{
		final double progress = Math.min(1.0, (double) stepsDone / steps);
		return baseDelayMs + (int) (Math.pow(progress, slowdownExponent) * slowdownDelayMs);
	}

	/** Total time from the start of the spin until the winner is announced. */
	int totalDurationMs()
	{
		int total = 0;
		for (int step = 0; step <= steps; step++)
		{
			total += delayAfter(step);
		}
		return total;
	}

	private static int between(Random random, int min, int max)
	{
		return min + random.nextInt(max - min + 1);
	}
}
