package com.vocablearn.analysis;

import java.time.Instant;

public record ConceptWeaknessDto(
		String conceptKey,
		String kind,
		String term,
		String meaning,
		String skillKey,
		String skillLabel,
		int score,
		double weakness,
		WeaknessStatus status,
		int attempts,
		int correctCount,
		int incorrectCount,
		Instant dueAt,
		Instant lastSeenAt) {
}
