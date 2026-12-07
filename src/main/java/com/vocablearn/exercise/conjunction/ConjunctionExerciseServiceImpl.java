package com.vocablearn.exercise.conjunction;

import com.vocablearn.content.conjunction.ConjunctionCategory;
import com.vocablearn.content.conjunction.ConjunctionCategoryRepository;
import com.vocablearn.content.conjunction.ConjunctionEntry;
import com.vocablearn.content.conjunction.ConjunctionEntryRepository;
import com.vocablearn.core.auth.AppUserRepository;
import com.vocablearn.core.exception.ResourceNotFoundException;
import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.Learnable;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseItemResultDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.ExerciseGeneratorFactory;
import com.vocablearn.exercise.engine.ExerciseGraderFactory;
import com.vocablearn.exercise.event.ExerciseAnsweredEvent;
import com.vocablearn.exercise.event.ItemOutcome;
import com.vocablearn.exercise.event.LearnableKind;
import com.vocablearn.exercise.passage.ExerciseServiceImpl;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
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
	private final ApplicationEventPublisher eventPublisher;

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

		publishAnswered(userId, type, entries, result.itemResults());

		return result;
	}

	/**
	 * Hands the per-item outcomes to whoever listens (analysis, adaptive...).
	 * Item ids the grader returned that don't belong to this set are dropped.
	 */
	private void publishAnswered(
			Long userId, ExerciseType type, List<ConjunctionEntry> entries, Collection<ExerciseItemResultDto> itemResults) {
		Set<String> knownIds = entries.stream().map(e -> e.getId().toString()).collect(Collectors.toSet());
		List<ItemOutcome> outcomes = itemResults.stream()
				.filter(r -> knownIds.contains(r.itemId()))
				.map(r -> new ItemOutcome(Long.valueOf(r.itemId()), r.correct()))
				.toList();
		if (!outcomes.isEmpty()) {
			eventPublisher.publishEvent(new ExerciseAnsweredEvent(userId, LearnableKind.CONJUNCTION_ENTRY, type, outcomes));
		}
	}

	private List<Learnable> asLearnables(List<ConjunctionEntry> entries) {
		return entries.stream().map(Learnable.class::cast).toList();
	}
}
