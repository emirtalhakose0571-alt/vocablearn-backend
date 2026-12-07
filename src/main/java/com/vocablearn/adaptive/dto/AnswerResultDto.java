package com.vocablearn.adaptive.dto;

import java.util.List;

public record AnswerResultDto(
		List<ItemFeedbackDto> feedback,
		int answeredItems,
		int totalItems,
		int correctUnits,
		int answeredUnits,
		int totalUnits,
		boolean completed) {
}
