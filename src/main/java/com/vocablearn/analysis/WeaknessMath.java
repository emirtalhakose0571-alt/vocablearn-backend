package com.vocablearn.analysis;

import java.time.Duration;
import java.time.Instant;

/**
 * Pure functions behind the weakness score.
 *
 * <p>Each node (skill or concept) keeps decayed evidence {@code N} (total
 * weight) and {@code W} (wrong weight). On an observation of weight {@code a}
 * ({@code x = 1} if wrong) at time {@code t}:
 * <pre>
 *   d  = gamma^a * 2^(-(t - decayedAt) / HALF_LIFE)
 *   N' = N*d + a
 *   W' = W*d + a*x
 *   weakness = (W' + alpha) / (N' + alpha + beta)
 * </pre>
 * A node never seen scores the prior (0.30); old evidence fades back toward it.
 */
public final class WeaknessMath {

	private static final double MILLIS_PER_DAY = 86_400_000.0;

	private WeaknessMath() {
	}

	/** Evidence after one observation. */
	public record Evidence(double total, double wrong) {
	}

	public static double timeDecay(Instant from, Instant to, double halfLifeDays) {
		if (from == null || to == null) {
			return 1.0;
		}
		double days = Math.max(0.0, Duration.between(from, to).toMillis() / MILLIS_PER_DAY);
		return Math.pow(2.0, -days / halfLifeDays);
	}

	public static Evidence observe(
			double total, double wrong, Instant decayedAt, Instant now, double gamma, double weight, boolean isWrong) {
		double d = Math.pow(gamma, weight) * timeDecay(decayedAt, now, WeaknessParams.HALF_LIFE_DAYS);
		return new Evidence(total * d + weight, wrong * d + (isWrong ? weight : 0.0));
	}

	public static double score(double total, double wrong) {
		return (wrong + WeaknessParams.PRIOR_ALPHA) / (total + WeaknessParams.PRIOR_ALPHA + WeaknessParams.PRIOR_BETA);
	}

	/** Weakness as of {@code now}, applying time decay without a new observation. */
	public static double scoreAt(double total, double wrong, Instant decayedAt, Instant now) {
		double d = timeDecay(decayedAt, now, WeaknessParams.HALF_LIFE_DAYS);
		return score(total * d, wrong * d);
	}

	/** How much real evidence backs the score, 0..1. */
	public static double confidenceAt(double total, Instant decayedAt, Instant now) {
		double n = total * timeDecay(decayedAt, now, WeaknessParams.HALF_LIFE_DAYS);
		return n / (n + WeaknessParams.PRIOR_ALPHA + WeaknessParams.PRIOR_BETA);
	}

	public static WeaknessStatus status(int attempts, double weakness) {
		if (attempts < WeaknessParams.MIN_ATTEMPTS) {
			return WeaknessStatus.INSUFFICIENT_DATA;
		}
		if (weakness >= WeaknessParams.WEAK_THRESHOLD) {
			return WeaknessStatus.WEAK;
		}
		return weakness >= WeaknessParams.OK_THRESHOLD ? WeaknessStatus.OK : WeaknessStatus.STRONG;
	}

	public static int displayScore(double weakness) {
		return (int) Math.round(weakness * 100);
	}
}
