package com.vocablearn.exercise.dto;

import java.util.List;

public record ExerciseSubmissionDto(
		List<ExerciseAnswerDto> answers,
		List<MatchAnswerDto> matchAnswers,
		List<TypingAnswerDto> typingAnswers,
		String sessionId) {

	public ExerciseSubmissionDto(
			List<ExerciseAnswerDto> answers, List<MatchAnswerDto> matchAnswers, List<TypingAnswerDto> typingAnswers) {
		this(answers, matchAnswers, typingAnswers, null);
	}
}
