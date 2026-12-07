package com.vocablearn.exercise.quiz;

/** One past-exam answer: question id and the picked letter (A–E). */
public record QuizAnswerDto(Long questionId, String selectedOption) {
}
