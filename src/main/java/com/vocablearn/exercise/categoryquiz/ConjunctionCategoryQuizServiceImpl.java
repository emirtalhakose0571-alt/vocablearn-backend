package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.content.conjunction.ConjunctionEntryRepository;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.CategoryQuizGenerator;
import com.vocablearn.exercise.passage.ExerciseServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * No attempt/mastery persistence here, unlike {@link ExerciseServiceImpl} --
 * this cross-category quiz is a practice tool rather than something tied to
 * a single passage/category's progress tracking schema.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ConjunctionCategoryQuizServiceImpl implements ConjunctionCategoryQuizService {

	private final ConjunctionEntryRepository conjunctionEntryRepository;
	private final CategoryQuizGenerator categoryQuizGenerator;

	@Override
	public ExerciseDto generate(int questionCount) {
		return categoryQuizGenerator.generate(conjunctionEntryRepository.findAll(), questionCount);
	}

	@Override
	public ExerciseResultDto submit(ExerciseSubmissionDto submission) {
		return categoryQuizGenerator.grade(submission);
	}
}
