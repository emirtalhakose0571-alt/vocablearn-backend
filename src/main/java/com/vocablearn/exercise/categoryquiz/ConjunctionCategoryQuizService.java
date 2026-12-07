package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;

public interface ConjunctionCategoryQuizService {

	ExerciseDto generate(Long userId, int questionCount);

	ExerciseResultDto submit(Long userId, ExerciseSubmissionDto submission);
}
