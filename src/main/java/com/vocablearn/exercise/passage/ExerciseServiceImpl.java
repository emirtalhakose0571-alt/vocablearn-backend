package com.vocablearn.exercise.passage;

import com.vocablearn.content.passage.Passage;
import com.vocablearn.content.passage.PassageRepository;
import com.vocablearn.content.passage.VocabularyWord;
import com.vocablearn.content.passage.VocabularyWordRepository;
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
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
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
	private final AnswerPublisher answerPublisher;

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

		answerPublisher.publish(userId, AnswerSource.PASSAGE_VOCAB, type,
				OutcomeBuilder.build(words, type, submission, result.itemResults(), item -> new ConceptRef(ConceptKeys.vocab(item.getLearnableId()), SkillKeys.vocabPassage(passageId))));

		return result;
	}

	private List<Learnable> asLearnables(List<VocabularyWord> words) {
		return words.stream().map(Learnable.class::cast).toList();
	}
}
