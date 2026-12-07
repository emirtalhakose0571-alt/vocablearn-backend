package com.vocablearn.exercise.question;


public interface QuestionService {

	QuestionSubmissionResultDto submit(Long userId, Long passageId, QuestionSubmissionDto submission);
}
