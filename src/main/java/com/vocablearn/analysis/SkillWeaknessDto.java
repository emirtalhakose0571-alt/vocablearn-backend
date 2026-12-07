package com.vocablearn.analysis;

import java.time.Instant;
import java.util.List;

/** One skill node for the dashboard. {@code score} is weakness × 100 (higher = weaker). */
public record SkillWeaknessDto(
		String skillKey,
		String label,
		String parentKey,
		String parentLabel,
		int score,
		double weakness,
		double confidence,
		WeaknessStatus status,
		int attempts,
		int correctCount,
		int incorrectCount,
		Instant lastSeenAt,
		Instant lastWrongAt,
		List<SkillWeaknessDto> children) {
}
