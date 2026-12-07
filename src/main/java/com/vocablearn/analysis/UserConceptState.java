package com.vocablearn.analysis;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Duration;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A user's state on one concrete concept ({@code vocab:412}, {@code conj:17},
 * {@code form:past_perfect}...): weakness score plus SM-2 style spaced
 * repetition fields that Aşama 3 schedules from.
 */
@Entity
@Table(name = "user_concept_state", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "concept_key"}))
@Getter
@Setter
@NoArgsConstructor
public class UserConceptState extends ScoredState {

	static final double MIN_EASE = 1.3;
	static final double MAX_EASE = 2.8;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "concept_key", nullable = false, length = 80)
	private String conceptKey;

	@Column(nullable = false, length = 20)
	private String kind;

	@Column(name = "skill_key", nullable = false, length = 80)
	private String skillKey;

	@Column(nullable = false)
	private double ease = 2.5;

	@Column(name = "interval_days", nullable = false)
	private double intervalDays;

	@Column(nullable = false)
	private int reps;

	@Column(nullable = false)
	private int lapses;

	@Column(name = "due_at")
	private Instant dueAt;

	/** Spaced-repetition update for a full-weight answer to this concept. */
	public void schedule(Instant now, boolean correct) {
		if (!correct) {
			reps = 0;
			lapses++;
			ease = Math.max(MIN_EASE, ease - 0.2);
			intervalDays = 0;
			dueAt = now.plus(Duration.ofMinutes(10));
			return;
		}
		boolean due = dueAt == null || !now.isBefore(dueAt) || reps == 0;
		if (!due) {
			return;
		}
		reps++;
		if (reps == 1) {
			intervalDays = 1;
		} else if (reps == 2) {
			intervalDays = 3;
		} else {
			intervalDays = intervalDays * ease;
		}
		ease = Math.min(MAX_EASE, ease + 0.05);
		dueAt = now.plus(Duration.ofMillis(Math.round(intervalDays * 86_400_000L)));
	}

	/** The user picked this concept instead of the right one: bring its review forward to within a day. */
	public void pullReviewForward(Instant now) {
		Instant soon = now.plus(Duration.ofDays(1));
		if (dueAt == null || dueAt.isAfter(soon)) {
			dueAt = soon;
		}
	}
}
