package com.vocablearn.exercise.question;

public record QuestionResultDto(
		Long questionId,
		boolean correct,
		int selectedOptionIndex,
		int correctOptionIndex) {
}
