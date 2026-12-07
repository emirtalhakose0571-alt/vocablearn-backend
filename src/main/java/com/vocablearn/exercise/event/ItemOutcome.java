package com.vocablearn.exercise.event;

import java.util.List;

/**
 * Result of one graded item.
 *
 * @param itemRef    what was asked, e.g. {@code vocab:412}, {@code cq:55}, {@code quizq:531#2}
 * @param skillKeys  leaf skills this outcome is evidence for (never empty)
 * @param concept    the expected concept, or {@code null} (e.g. reading questions)
 * @param correct    whether the user got it right
 * @param chosen     the concept the user picked instead (wrong answers only), or {@code null}
 * @param answerText raw typed text / option letter / option index, or {@code null}
 */
public record ItemOutcome(
		String itemRef,
		List<String> skillKeys,
		ConceptRef concept,
		boolean correct,
		ConceptRef chosen,
		String answerText) {

	public ItemOutcome {
		skillKeys = List.copyOf(skillKeys);
		if (skillKeys.isEmpty()) {
			throw new IllegalArgumentException("ItemOutcome needs at least one skill key: " + itemRef);
		}
	}
}
