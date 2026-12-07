package com.vocablearn.exercise.event;

/** Which screen/endpoint an answer came from. Stored in the analysis answer log. */
public enum AnswerSource {
	PASSAGE_VOCAB,
	CONJUNCTION_EXERCISE,
	CONJUNCTION_CATEGORY_QUIZ,
	MODAL_CATEGORY_QUIZ,
	MODAL_TRANSLATION_QUIZ,
	PASSAGE_QUESTION,
	EXAM_QUIZ,
	/** Aşama 3 kişisel çalışma oturumu. */
	ADAPTIVE
}
