package com.vocablearn.analysis;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/** Score fields shared by per-skill and per-concept state rows. */
@MappedSuperclass
@Getter
@Setter
public abstract class ScoredState {

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "correct_count", nullable = false)
	private int correctCount;

	@Column(name = "incorrect_count", nullable = false)
	private int incorrectCount;

	@Column(name = "w_total", nullable = false)
	private double wTotal;

	@Column(name = "w_wrong", nullable = false)
	private double wWrong;

	@Column(name = "weakness_score", nullable = false)
	private double weaknessScore = WeaknessParams.PRIOR_MEAN;

	@Column(name = "decayed_at", nullable = false)
	private Instant decayedAt;

	@Column(name = "last_seen_at")
	private Instant lastSeenAt;

	@Column(name = "last_wrong_at")
	private Instant lastWrongAt;

	/**
	 * Applies one observation. Raw counters only move for full-weight
	 * observations (a collateral "you picked this instead" hit changes the
	 * score but is not counted as an answer to this node).
	 */
	public void observe(Instant now, double gamma, double weight, boolean wrong) {
		WeaknessMath.Evidence evidence = WeaknessMath.observe(wTotal, wWrong, decayedAt, now, gamma, weight, wrong);
		wTotal = evidence.total();
		wWrong = evidence.wrong();
		decayedAt = now;
		weaknessScore = WeaknessMath.score(wTotal, wWrong);
		if (weight >= 1.0) {
			attempts++;
			if (wrong) {
				incorrectCount++;
			} else {
				correctCount++;
			}
			lastSeenAt = now;
		}
		if (wrong) {
			lastWrongAt = now;
		}
	}

	public double weaknessAt(Instant now) {
		return WeaknessMath.scoreAt(wTotal, wWrong, decayedAt, now);
	}

	public double confidenceAt(Instant now) {
		return WeaknessMath.confidenceAt(wTotal, decayedAt, now);
	}
}
