package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;

/**
 * General (cross-category) "what does this modal mean in Turkish?" quiz,
 * sampled from every modal category rather than a single one -- the "genel
 * test" / İngilizce-Türkçe çeviri testi counterpart of the per-category
 * MULTIPLE_CHOICE game.
 */
public interface ModalTranslationQuizService {

	ExerciseDto generate(Long userId, int questionCount);

	ExerciseResultDto submit(Long userId, ExerciseSubmissionDto submission);
}
