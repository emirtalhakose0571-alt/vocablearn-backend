package com.vocablearn.exercise.quiz;

import java.util.List;

/** Per-question result; {@code skillKeys} tell the UI which topic the question belongs to. */
public record QuizAnswerResultDto(Long questionId, boolean correct, String correctOption, List<String> skillKeys) {
}
