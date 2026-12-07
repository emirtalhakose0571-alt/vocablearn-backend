package com.vocablearn.exercise.event;

import com.vocablearn.core.learning.ExerciseType;
import java.time.Instant;
import java.util.List;

/**
 * Published by the exercise module after every graded submission.
 *
 * <p>This is the only bridge between the exercise engine (Aşama 1) and the
 * modules that learn from answers (Aşama 2 analysis, Aşama 3 adaptive). The
 * exercise module never calls those modules directly, so either of them can
 * be added, removed or switched off without touching exercise code.
 *
 * @param exerciseType {@code null} for comprehension questions and past-exam quizzes
 */
public record ExerciseAnsweredEvent(
		Long userId,
		AnswerSource source,
		ExerciseType exerciseType,
		Instant answeredAt,
		List<ItemOutcome> outcomes) {
}
