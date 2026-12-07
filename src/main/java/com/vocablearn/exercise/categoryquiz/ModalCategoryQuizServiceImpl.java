package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.content.modal.ModalEntryRepository;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.ModalCategoryQuizGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ModalCategoryQuizServiceImpl implements ModalCategoryQuizService {

	private final ModalEntryRepository modalEntryRepository;
	private final ModalCategoryQuizGenerator modalCategoryQuizGenerator;

	@Override
	public ExerciseDto generate(int questionCount) {
		return modalCategoryQuizGenerator.generate(modalEntryRepository.findAll(), questionCount);
	}

	@Override
	public ExerciseResultDto submit(ExerciseSubmissionDto submission) {
		return modalCategoryQuizGenerator.grade(submission);
	}
}
