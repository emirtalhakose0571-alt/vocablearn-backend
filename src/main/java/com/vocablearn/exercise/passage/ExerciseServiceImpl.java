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
import com.vocablearn.exercise.engine.IssuedGameSupport;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import java.time.Clock;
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
	private final IssuedGameSupport gameSupport;
	private final ExerciseAttemptRepository exerciseAttemptRepository;
	private final AppUserRepository appUserRepository;
	private final AnswerPublisher answerPublisher;
	private final Clock clock;

	/** Issues the game on a server-side session: the client gets opaque ids, the answer key stays here. */
	@Override
	public ExerciseDto generate(Long userId, Long passageId, ExerciseType type) {
		Passage passage = passageRepository.findById(passageId)
				.orElseThrow(() -> new ResourceNotFoundException("Passage not found: " + passageId));
		List<VocabularyWord> words = vocabularyWordRepository.findByPassageIdOrderByOrderIndexAsc(passage.getId());
		ExerciseDto generated = generatorFactory.get(type).generate(asLearnables(words));
		return gameSupport.issue(userId, purpose(type), passageId, type, generated, words);
	}

	@Override
	public ExerciseResultDto submit(Long userId, Long passageId, ExerciseType type, ExerciseSubmissionDto submission) {
		Passage passage = passageRepository.findById(passageId)
				.orElseThrow(() -> new ResourceNotFoundException("Passage not found: " + passageId));
		List<VocabularyWord> words = vocabularyWordRepository.findByPassageIdOrderByOrderIndexAsc(passageId);
		IssuedGameSupport.Submitted submitted = gameSupport.submit(userId, purpose(type), passageId, type, submission,
				words, item -> new ConceptRef(ConceptKeys.vocab(item.getLearnableId()), SkillKeys.vocabPassage(passageId)));

		if (submitted.completedNow()) {
			ExerciseAttempt attempt = new ExerciseAttempt();
			attempt.setUser(appUserRepository.getReferenceById(userId));
			attempt.setPassage(passage);
			attempt.setExerciseType(type);
			attempt.setTotalItems(submitted.totalItems());
			attempt.setCorrectItems(submitted.correctItems());
			attempt.setAnsweredAt(clock.instant());
			exerciseAttemptRepository.save(attempt);
		}

		answerPublisher.publish(userId, AnswerSource.PASSAGE_VOCAB, type, submitted.firstOutcomes());
		return submitted.result();
	}

	private static String purpose(ExerciseType type) {
		return IssuedGameSupport.purpose("PASSAGE", type);
	}

	private List<Learnable> asLearnables(List<VocabularyWord> words) {
		return words.stream().map(Learnable.class::cast).toList();
	}
}
