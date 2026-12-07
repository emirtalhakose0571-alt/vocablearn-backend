package com.vocablearn.analysis;

import com.vocablearn.content.passage.Passage;
import com.vocablearn.content.passage.PassageRepository;
import com.vocablearn.content.passage.VocabularyWordRepository;
import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.exercise.question.QuestionAttempt;
import com.vocablearn.exercise.question.QuestionAttemptRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@AnalysisModule
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProgressServiceImpl implements ProgressService {

	/** A word counts as "mastered" once answered correctly this many times. */
	private static final int MASTERY_THRESHOLD = 3;

	private static final String PASSAGE_SKILL_PREFIX = "vocab.passage.";

	private final PassageRepository passageRepository;
	private final VocabularyWordRepository vocabularyWordRepository;
	private final UserConceptStateRepository conceptStateRepository;
	private final QuestionAttemptRepository questionAttemptRepository;

	@Override
	public ProgressDto getProgress(Long userId) {
		List<Passage> passages = passageRepository.findAllByOrderByOrderIndexAsc();
		List<UserConceptState> words = conceptStateRepository.findByUserIdAndKind(userId, ConceptKeys.VOCAB);
		List<QuestionAttempt> attempts = questionAttemptRepository.findByUserId(userId);

		Map<Long, Long> masteredWordsByPassage = words.stream()
				.filter(w -> w.getCorrectCount() >= MASTERY_THRESHOLD)
				.map(w -> passageIdOf(w.getSkillKey()))
				.filter(Objects::nonNull)
				.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));

		Map<Long, List<QuestionAttempt>> attemptsByPassage = attempts.stream()
				.collect(Collectors.groupingBy(a -> a.getQuestion().getPassage().getId()));

		List<PassageProgressDto> passageProgress = passages.stream()
				.map(passage -> {
					long totalWords = vocabularyWordRepository.countByPassageId(passage.getId());
					long masteredWords = masteredWordsByPassage.getOrDefault(passage.getId(), 0L);
					List<QuestionAttempt> passageAttempts =
							attemptsByPassage.getOrDefault(passage.getId(), List.of());
					long questionsCorrect = passageAttempts.stream().filter(QuestionAttempt::isCorrect).count();
					return new PassageProgressDto(
							passage.getId(),
							passage.getTitle(),
							(int) totalWords,
							(int) masteredWords,
							passageAttempts.size(),
							(int) questionsCorrect);
				})
				.toList();

		int totalWords = passageProgress.stream().mapToInt(PassageProgressDto::totalWords).sum();
		int masteredWords = passageProgress.stream().mapToInt(PassageProgressDto::masteredWords).sum();
		int questionsAnswered = attempts.size();
		int questionsCorrect = (int) attempts.stream().filter(QuestionAttempt::isCorrect).count();

		return new ProgressDto(totalWords, masteredWords, questionsAnswered, questionsCorrect, passageProgress);
	}

	/** {@code vocab.passage.12} -&gt; 12. */
	static Long passageIdOf(String skillKey) {
		if (skillKey == null || !skillKey.startsWith(PASSAGE_SKILL_PREFIX)) {
			return null;
		}
		try {
			return Long.valueOf(skillKey.substring(PASSAGE_SKILL_PREFIX.length()));
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
