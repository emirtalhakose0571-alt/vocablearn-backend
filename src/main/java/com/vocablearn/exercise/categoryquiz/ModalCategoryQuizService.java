package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;

/** Cross-category "which modal function does this belong to?" quiz -- see ModalCategoryQuizGenerator. */
public interface ModalCategoryQuizService {

	ExerciseDto generate(Long userId, int questionCount);

	ExerciseResultDto submit(Long userId, ExerciseSubmissionDto submission);
}
