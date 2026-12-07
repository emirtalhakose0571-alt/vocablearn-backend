package com.vocablearn.content.modal;

public record ModalEntryDto(
		Long id,
		int order,
		String englishTerm,
		String turkishMeaning,
		String exampleSentence) {
}
