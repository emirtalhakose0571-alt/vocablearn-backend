package com.vocablearn.adaptive.dto;

import java.util.List;

/** {@code dueToday} is the backlog capped by what is left of today's review budget. */
public record AdaptiveSummaryDto(int dueToday, int backlog, int reviewedToday, int dailyCap, int newAvailable,
		List<FocusSkillDto> focusSkills) {
}
