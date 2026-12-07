package com.vocablearn.exercise.passage;

import com.vocablearn.content.passage.Passage;
import com.vocablearn.content.passage.PassageRepository;
import com.vocablearn.content.passage.VocabularyWord;
import com.vocablearn.content.passage.VocabularyWordRepository;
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
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ExerciseServiceImpl implements ExerciseService {

	private final VocabularyWordRepository vocabularyWordRepository;
	private final PassageRepository passageRepository;
	private final ExerciseGeneratorFactory generatorFactory;
	private final ExerciseGraderFactory graderFactory;
	private final ExerciseAttemptRepository exerciseAttemptRepository;
	private final AppUserRepository appUserRepository;
	private final ApplicationEventPublisher eventPublisher;

	@Override
	@Transactional(readOnly = true)
	public ExerciseDto generate(Long passageId, ExerciseType type) {
		List<VocabularyWord> words = vocabularyWordRepository.findByPassageIdOrderByOrderIndexAsc(passageId);
		return generatorFactory.get(type).generate(asLearnables(words));
	}

	@Override
	public ExerciseResultDto submit(Long userId, Long passageId, ExerciseType type, ExerciseSubmissionDto submission) {
		List<VocabularyWord> words = vocabularyWordRepository.findByPassageIdOrderByOrderIndexAsc(passageId);
		ExerciseResultDto result = graderFactory.get(type).grade(asLearnables(words), submission);

		Passage passage = passageRepository.findById(passageId)
				.orElseThrow(() -> new ResourceNotFoundException("Passage not found: " + passageId));

		ExerciseAttempt attempt = new ExerciseAttempt();
		attempt.setUser(appUserRepository.getReferenceById(userId));
		attempt.setPassage(passage);
		attempt.setExerciseType(type);
		attempt.setTotalItems(result.totalCount());
		attempt.setCorrectItems(result.correctCount());
		attempt.setAnsweredAt(Instant.now());
		exerciseAttemptRepository.save(attempt);

		publishAnswered(userId, type, words, result.itemResults());

		return result;
	}

	/**
	 * Hands the per-item outcomes to whoever listens (analysis, adaptive...).
	 * Item ids the grader returned that don't belong to this set are dropped.
	 */
	private void publishAnswered(
			Long userId, ExerciseType type, List<VocabularyWord> words, Collection<ExerciseItemResultDto> itemResults) {
		Set<String> knownIds = words.stream().map(e -> e.getId().toString()).collect(Collectors.toSet());
		List<ItemOutcome> outcomes = itemResults.stream()
				.filter(r -> knownIds.contains(r.itemId()))
				.map(r -> new ItemOutcome(Long.valueOf(r.itemId()), r.correct()))
				.toList();
		if (!outcomes.isEmpty()) {
			eventPublisher.publishEvent(new ExerciseAnsweredEvent(userId, LearnableKind.VOCABULARY_WORD, type, outcomes));
		}
	}

	private List<Learnable> asLearnables(List<VocabularyWord> words) {
		return words.stream().map(Learnable.class::cast).toList();
	}
}
