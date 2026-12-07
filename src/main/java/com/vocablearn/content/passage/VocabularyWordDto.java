package com.vocablearn.content.passage;

public record VocabularyWordDto(
		Long id,
		int order,
		String englishTerm,
		String turkishMeaning,
		String exampleSentence) {
}
