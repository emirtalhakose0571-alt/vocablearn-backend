package com.vocablearn.content.conjunction;

public record ConjunctionEntryDto(
		Long id,
		int order,
		String englishTerm,
		String turkishMeaning,
		String exampleSentence) {
}
