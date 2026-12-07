package com.vocablearn.adaptive.dto;

import java.util.List;

public record ItemFeedbackDto(
		String itemId,
		boolean correct,
		String correctOptionId,
		String selectedOptionId,
		List<PairResultDto> pairResults,
		List<PairAnswerDto> correctPairs,
		ExplanationDto explanation) {
}
