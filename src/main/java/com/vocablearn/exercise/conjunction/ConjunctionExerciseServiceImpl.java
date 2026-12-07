package com.vocablearn.exercise.conjunction;

import com.vocablearn.content.conjunction.ConjunctionCategory;
import com.vocablearn.content.conjunction.ConjunctionCategoryRepository;
import com.vocablearn.content.conjunction.ConjunctionEntry;
import com.vocablearn.content.conjunction.ConjunctionEntryRepository;
import com.vocablearn.core.auth.AppUserRepository;
import com.vocablearn.core.exception.ResourceNotFoundException;
import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.Learnable;
import com.vocablearn.core.learning.SkillKeys;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.ExerciseGeneratorFactory;
import com.vocablearn.exercise.engine.ExerciseGraderFactory;
import com.vocablearn.exercise.engine.OutcomeBuilder;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.passage.ExerciseServiceImpl;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mirrors {@link ExerciseServiceImpl} exactly, just scoped to
 * {@link ConjunctionEntry}/{@link ConjunctionCategory} instead of
 * {@link com.vocablearn.content.passage.VocabularyWord}/{@link com.vocablearn.content.passage.Passage}
 * -- the whole point of {@link Learnable} is that this duplication is
 * confined to the thin service layer (fetch + persist attempt + publish event) while
 * the generator/grader Strategy classes underneath are fully shared.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ConjunctionExerciseServiceImpl implements ConjunctionExerciseService {

	private final ConjunctionEntryRepository conjunctionEntryRepository;
	private final ConjunctionCategoryRepository conjunctionCategoryRepository;
	private final ExerciseGeneratorFactory generatorFactory;
	private final ExerciseGraderFactory graderFactory;
	private final ConjunctionExerciseAttemptRepository conjunctionExerciseAttemptRepository;
	private final AppUserRepository appUserRepository;
	private final AnswerPublisher answerPublisher;

	@Override
	@Transactional(readOnly = true)
	public ExerciseDto generate(Long categoryId, ExerciseType type) {
		List<ConjunctionEntry> entries = conjunctionEntryRepository.findByCategoryIdOrderByOrderIndexAsc(categoryId);
		return generatorFactory.get(type).generate(asLearnables(entries));
	}

	@Override
	public ExerciseResultDto submit(
			Long userId, Long categoryId, ExerciseType type, ExerciseSubmissionDto submission) {
		List<ConjunctionEntry> entries = conjunctionEntryRepository.findByCategoryIdOrderByOrderIndexAsc(categoryId);
		ExerciseResultDto result = graderFactory.get(type).grade(asLearnables(entries), submission);

		ConjunctionCategory category = conjunctionCategoryRepository.findById(categoryId)
				.orElseThrow(() -> new ResourceNotFoundException("Conjunction category not found: " + categoryId));

		ConjunctionExerciseAttempt attempt = new ConjunctionExerciseAttempt();
		attempt.setUser(appUserRepository.getReferenceById(userId));
		attempt.setCategory(category);
		attempt.setExerciseType(type);
		attempt.setTotalItems(result.totalCount());
		attempt.setCorrectItems(result.correctCount());
		attempt.setAnsweredAt(Instant.now());
		conjunctionExerciseAttemptRepository.save(attempt);

		answerPublisher.publish(userId, AnswerSource.CONJUNCTION_EXERCISE, type,
				OutcomeBuilder.build(entries, type, submission, result.itemResults(), item -> new ConceptRef(ConceptKeys.conjunction(item.getLearnableId()), SkillKeys.conjunctionCategory(categoryId))));

		return result;
	}

	private List<Learnable> asLearnables(List<ConjunctionEntry> entries) {
		return entries.stream().map(Learnable.class::cast).toList();
	}
}
