package com.vocablearn.content.quiz;

public record QuizSetSummaryDto(
		Long id,
		int order,
		String title,
		String description,
		int questionCount) {
}
