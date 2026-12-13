package com.vocablearn.exercise.conjunction;

import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;

public interface ConjunctionExerciseService {

	ExerciseDto generate(Long userId, Long categoryId, ExerciseType type);

	ExerciseResultDto submit(Long userId, Long categoryId, ExerciseType type, ExerciseSubmissionDto submission);
}
