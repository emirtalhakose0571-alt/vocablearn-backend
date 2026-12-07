package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.content.modal.ModalEntry;
import com.vocablearn.content.modal.ModalEntryRepository;
import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.SkillKeys;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.ModalCategoryQuizGenerator;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ModalCategoryQuizServiceImpl implements ModalCategoryQuizService {

	private final ModalEntryRepository modalEntryRepository;
	private final ModalCategoryQuizGenerator modalCategoryQuizGenerator;
	private final AnswerPublisher answerPublisher;

	@Override
	public ExerciseDto generate(int questionCount) {
		return modalCategoryQuizGenerator.generate(modalEntryRepository.findAll(), questionCount);
	}

	@Override
	@Transactional
	public ExerciseResultDto submit(Long userId, ExerciseSubmissionDto submission) {
		ExerciseResultDto result = modalCategoryQuizGenerator.grade(submission);
		Map<Long, ModalEntry> entriesById = modalEntryRepository.findAllById(CategoryQuizOutcomes.referencedIds(submission)).stream()
				.collect(Collectors.toMap(ModalEntry::getId, Function.identity()));
		answerPublisher.publish(userId, AnswerSource.MODAL_CATEGORY_QUIZ, ExerciseType.MULTIPLE_CHOICE,
				CategoryQuizOutcomes.build(submission, result, entriesById, entry -> new ConceptRef(
						ConceptKeys.modal(entry.getId()), SkillKeys.modalCategory(entry.getCategory().getId()))));
		return result;
	}
}
