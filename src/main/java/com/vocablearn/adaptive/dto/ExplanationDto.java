package com.vocablearn.adaptive.dto;

/** Shown after answering: the right term and meaning, an example, and what the user mixed it up with. */
public record ExplanationDto(String term, String meaning, String example, String chosenTerm, String chosenMeaning,
		String note) {
}
