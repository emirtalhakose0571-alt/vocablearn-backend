package com.vocablearn.content.conjunction;

public record ConjunctionCategorySummaryDto(
		Long id,
		int order,
		String title,
		String usageNote,
		int entryCount) {
}
