package com.vocablearn.exercise.event;

import com.vocablearn.core.learning.ExerciseType;
import java.util.List;

/**
 * Published by the exercise module after every graded submission.
 *
 * <p>This is the only bridge between the exercise engine (Aşama 1) and the
 * modules that learn from answers (Aşama 2 analysis, Aşama 3 adaptive). The
 * exercise module never calls those modules directly, so either of them can
 * be added, removed or switched off without touching exercise code.
 */
public record ExerciseAnsweredEvent(
		Long userId,
		LearnableKind kind,
		ExerciseType exerciseType,
		List<ItemOutcome> outcomes) {
}
