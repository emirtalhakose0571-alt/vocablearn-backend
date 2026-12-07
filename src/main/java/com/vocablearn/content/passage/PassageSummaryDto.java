package com.vocablearn.content.passage;

public record PassageSummaryDto(
		Long id,
		int order,
		String title,
		String level,
		int vocabularyCount) {
}
