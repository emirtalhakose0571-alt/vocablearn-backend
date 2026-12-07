package com.vocablearn.exercise.quiz;

import java.util.List;

public record QuizAnswerSubmissionResultDto(List<QuizAnswerResultDto> results, int correctCount, int totalCount) {
}
