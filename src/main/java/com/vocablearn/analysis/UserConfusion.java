package com.vocablearn.analysis;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Directed confusion: the right answer was {@code expectedKey}, the user chose {@code chosenKey}. */
@Entity
@Table(name = "user_confusion",
		uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "expected_key", "chosen_key"}))
@Getter
@Setter
@NoArgsConstructor
public class UserConfusion {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "expected_key", nullable = false, length = 80)
	private String expectedKey;

	@Column(name = "chosen_key", nullable = false, length = 80)
	private String chosenKey;

	@Column(nullable = false, length = 20)
	private String kind;

	@Column(name = "hit_count", nullable = false)
	private int hitCount;

	@Column(nullable = false)
	private double weight;

	@Column(name = "decayed_at", nullable = false)
	private Instant decayedAt;

	@Column(name = "last_at", nullable = false)
	private Instant lastAt;

	public void hit(Instant now) {
		weight = weight * WeaknessMath.timeDecay(decayedAt, now, WeaknessParams.CONFUSION_HALF_LIFE_DAYS) + 1.0;
		hitCount++;
		decayedAt = now;
		lastAt = now;
	}

	public double strengthAt(Instant now) {
		return weight * WeaknessMath.timeDecay(decayedAt, now, WeaknessParams.CONFUSION_HALF_LIFE_DAYS);
	}
}
