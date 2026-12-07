package com.vocablearn.exercise.dto;

import java.util.List;

/**
 * Response shape is a discriminated union over {@code exerciseType}:
 * MULTIPLE_CHOICE/FILL_BLANK populate {@code items}; MATCHING populates
 * {@code matchLeftItems}/{@code matchRightItems} instead. {@code sessionId}
 * is set when the server keeps the answer key (category quizzes) and must be
 * sent back with the submission.
 */
public record ExerciseDto(
		String exerciseType,
		List<ExerciseItemDto> items,
		List<MatchPairItemDto> matchLeftItems,
		List<MatchPairItemDto> matchRightItems,
		String sessionId) {

	public ExerciseDto(String exerciseType, List<ExerciseItemDto> items, List<MatchPairItemDto> matchLeftItems,
			List<MatchPairItemDto> matchRightItems) {
		this(exerciseType, items, matchLeftItems, matchRightItems, null);
	}

	/** Same exercise bound to a server-issued session (answer key stored server-side). */
	public ExerciseDto withSession(String newSessionId, List<ExerciseItemDto> newItems) {
		return new ExerciseDto(exerciseType, newItems, matchLeftItems, matchRightItems, newSessionId);
	}

	public static ExerciseDto ofItems(String exerciseType, List<ExerciseItemDto> items) {
		return new ExerciseDto(exerciseType, items, null, null);
	}

	public static ExerciseDto ofMatchPairs(
			String exerciseType, List<MatchPairItemDto> left, List<MatchPairItemDto> right) {
		return new ExerciseDto(exerciseType, null, left, right);
	}
}
