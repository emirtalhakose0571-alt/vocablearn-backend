package com.vocablearn.exercise.passage;

import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;

public interface ExerciseService {

	ExerciseDto generate(Long userId, Long passageId, ExerciseType type);

	ExerciseResultDto submit(Long userId, Long passageId, ExerciseType type, ExerciseSubmissionDto submission);
}
