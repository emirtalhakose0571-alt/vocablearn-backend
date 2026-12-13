package com.vocablearn.adaptive;

import java.time.Duration;
import java.time.ZoneId;

/** Every tuning constant of Aşama 3 (see docs/stage3-adaptive-design.md §3–§5). */
public final class AdaptiveParams {

	public static final int DEFAULT_SIZE = 15;
	public static final int MIN_SIZE = 5;
	public static final int MAX_SIZE = 30;

	public static final double SHARE_WEAK = 0.25;
	public static final double SHARE_NEW = 0.15;
	public static final double SHARE_EXAM = 0.20;

	/** weight(x) = (EPS + x)^ALPHA: sharpens differences in weakness, EPS keeps strong skills reachable. */
	public static final double ALPHA = 2.0;
	public static final double EPS = 0.05;
	/** Share of the weak-skill draw that is uniform exploration. */
	public static final double ETA = 0.10;
	public static final int MAX_PER_SKILL = 3;
	/** Reading questions come with a whole passage: at most this share of a session (at least one). */
	public static final double MAX_READING_SHARE = 0.20;

	public static int maxReading(int size) {
		return Math.max(1, (int) Math.round(MAX_READING_SHARE * size));
	}

	public static final int WEAK_SKILL_POOL = 12;
	public static final int WEAK_MIN_ATTEMPTS = 3;
	public static final double WEAK_MIN = 0.25;
	public static final double PRIOR = 0.30;

	public static final int DAILY_REVIEW_CAP = 40;
	public static final Duration RECENT_CONCEPT = Duration.ofHours(12);
	public static final Duration RECENT_EXAM = Duration.ofDays(30);
	public static final Duration SESSION_TTL = Duration.ofHours(2);
	public static final ZoneId ZONE = ZoneId.of("Europe/Istanbul");

	public static final int OPTION_COUNT = 5;
	public static final int MAX_CONFUSED = 2;
	public static final double MIN_CONFUSION_STRENGTH = 0.2;
	public static final double STAGE_BUMP_PROBABILITY = 0.25;

	public static final double W_NEW_VOCAB = 0.6;
	public static final double W_NEW_CONJ = 0.2;
	public static final double W_NEW_MODAL = 0.2;

	public static final String PURPOSE = "ADAPTIVE";

	private AdaptiveParams() {
	}

	public static double weight(double weakness) {
		return Math.pow(EPS + Math.max(0, weakness), ALPHA);
	}
}
