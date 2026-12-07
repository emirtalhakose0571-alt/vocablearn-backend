package com.vocablearn.exercise.quiz;

/** Grades past-exam answers server-side and reports them to the analysis module. */
public interface QuizAnswerService {

	QuizAnswerSubmissionResultDto submit(Long userId, Long quizSetId, QuizAnswerSubmissionDto submission);
}
