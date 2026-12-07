package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.content.modal.ModalEntry;
import com.vocablearn.content.modal.ModalEntryRepository;
import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.Learnable;
import com.vocablearn.core.learning.SkillKeys;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.ExerciseGeneratorFactory;
import com.vocablearn.exercise.engine.ExerciseGraderFactory;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reuses the exact same MULTIPLE_CHOICE Strategy classes {@code
 * ConjunctionExerciseService} uses per-category, just fed a random sample
 * drawn from every modal category at once -- grading is id-equality and
 * doesn't care which category an entry came from, so no new grading logic
 * is needed.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ModalTranslationQuizServiceImpl implements ModalTranslationQuizService {

	private final ModalEntryRepository modalEntryRepository;
	private final ExerciseGeneratorFactory exerciseGeneratorFactory;
	private final ExerciseGraderFactory exerciseGraderFactory;
	private final AnswerPublisher answerPublisher;

	@Override
	public ExerciseDto generate(int questionCount) {
		List<ModalEntry> allEntries = new ArrayList<>(modalEntryRepository.findAll());
		Collections.shuffle(allEntries);
		List<Learnable> sample = new ArrayList<>(allEntries.subList(0, Math.min(questionCount, allEntries.size())));
		return exerciseGeneratorFactory.get(ExerciseType.MULTIPLE_CHOICE).generate(sample);
	}

	@Override
	@Transactional
	public ExerciseResultDto submit(Long userId, ExerciseSubmissionDto submission) {
		ExerciseResultDto result = exerciseGraderFactory.get(ExerciseType.MULTIPLE_CHOICE).grade(List.of(), submission);
		Map<Long, ModalEntry> entriesById = modalEntryRepository.findAllById(CategoryQuizOutcomes.referencedIds(submission)).stream()
				.collect(Collectors.toMap(ModalEntry::getId, Function.identity()));
		answerPublisher.publish(userId, AnswerSource.MODAL_TRANSLATION_QUIZ, ExerciseType.MULTIPLE_CHOICE,
				CategoryQuizOutcomes.build(submission, result, entriesById, entry -> new ConceptRef(
						ConceptKeys.modal(entry.getId()), SkillKeys.modalCategory(entry.getCategory().getId()))));
		return result;
	}
}
