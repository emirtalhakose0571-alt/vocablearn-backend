package com.vocablearn.analysis;

/** Constants of the weakness score (see {@link WeaknessMath} and backend/README.md). */
public final class WeaknessParams {

	/** Time half-life of evidence, in days: an answer from 30 days ago counts half. */
	public static final double HALF_LIFE_DAYS = 30.0;
	/** Per-observation retention for concepts (effective window ≈ 10 answers). */
	public static final double GAMMA_CONCEPT = 0.90;
	/** Per-observation retention for skills (effective window ≈ 33 answers). */
	public static final double GAMMA_SKILL = 0.97;
	/** Beta prior: mean 0.30, strength 4 pseudo-answers. */
	public static final double PRIOR_ALPHA = 1.2;
	public static final double PRIOR_BETA = 2.8;
	/** Weight of the wrong observation given to the concept the user picked instead. */
	public static final double COLLATERAL_WEIGHT = 0.5;
	/** Below this many answers a node is reported as INSUFFICIENT_DATA. */
	public static final int MIN_ATTEMPTS = 3;
	public static final double CONFUSION_HALF_LIFE_DAYS = 45.0;
	public static final double WEAK_THRESHOLD = 0.45;
	public static final double OK_THRESHOLD = 0.25;

	public static final double PRIOR_MEAN = PRIOR_ALPHA / (PRIOR_ALPHA + PRIOR_BETA);

	private WeaknessParams() {
	}
}
