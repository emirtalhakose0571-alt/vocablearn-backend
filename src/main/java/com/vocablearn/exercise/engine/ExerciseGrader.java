package com.vocablearn.exercise.engine;

import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.Learnable;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import java.util.List;

/** Strategy interface: one implementation per {@link ExerciseType}, selected by {@link ExerciseGraderFactory}. */
public interface ExerciseGrader {

	ExerciseType supports();

	ExerciseResultDto grade(List<Learnable> items, ExerciseSubmissionDto submission);
}
