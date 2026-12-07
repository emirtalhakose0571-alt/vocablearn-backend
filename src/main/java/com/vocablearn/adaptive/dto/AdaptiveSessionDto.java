package com.vocablearn.adaptive.dto;

import java.time.Instant;
import java.util.List;

public record AdaptiveSessionDto(
		String sessionId,
		Instant expiresAt,
		PlanDto plan,
		List<FocusSkillDto> focusSkills,
		int totalUnits,
		int answeredUnits,
		int correctUnits,
		boolean completed,
		List<AdaptiveItemDto> items) {
}
