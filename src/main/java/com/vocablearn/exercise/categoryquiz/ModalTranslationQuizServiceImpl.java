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
@Transactional
public class ModalTranslationQuizServiceImpl implements ModalTranslationQuizService {

	private final ModalEntryRepository modalEntryRepository;
	private final ExerciseGeneratorFactory exerciseGeneratorFactory;
	private final AnswerPublisher answerPublisher;
	private final IssuedQuizSupport issuedQuizSupport;

	@Override
	public ExerciseDto generate(Long userId, int questionCount) {
		questionCount = IssuedQuizSupport.clampCount(questionCount);
		List<ModalEntry> allEntries = new ArrayList<>(modalEntryRepository.findAll());
		Collections.shuffle(allEntries);
		List<Learnable> sample = new ArrayList<>(allEntries.subList(0, Math.min(questionCount, allEntries.size())));
		return issuedQuizSupport.issue(
				userId, AnswerSource.MODAL_TRANSLATION_QUIZ, exerciseGeneratorFactory.get(ExerciseType.MULTIPLE_CHOICE).generate(sample));
	}

	@Override
	@Transactional
	public ExerciseResultDto submit(Long userId, ExerciseSubmissionDto submission) {
		IssuedQuizSupport.Graded graded = issuedQuizSupport.grade(userId, AnswerSource.MODAL_TRANSLATION_QUIZ, submission);
		Map<Long, ModalEntry> entriesById = modalEntryRepository.findAllById(CategoryQuizOutcomes.referencedIds(graded.items())).stream()
				.collect(Collectors.toMap(ModalEntry::getId, Function.identity()));
		answerPublisher.publish(userId, AnswerSource.MODAL_TRANSLATION_QUIZ, ExerciseType.MULTIPLE_CHOICE,
				CategoryQuizOutcomes.build(graded.items(), entriesById, entry -> new ConceptRef(
						ConceptKeys.modal(entry.getId()), SkillKeys.modalCategory(entry.getCategory().getId()))));
		return graded.result();
	}
}
