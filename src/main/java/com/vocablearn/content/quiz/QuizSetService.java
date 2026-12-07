package com.vocablearn.content.quiz;

import java.util.List;

public interface QuizSetService {

	List<QuizSetSummaryDto> listQuizSets();

	QuizSetDetailDto getQuizSetDetail(Long quizSetId);
}
