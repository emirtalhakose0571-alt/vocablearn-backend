package com.vocablearn.exercise.passage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vocablearn.content.passage.Passage;
import com.vocablearn.content.passage.PassageRepository;
import com.vocablearn.content.passage.VocabularyWord;
import com.vocablearn.content.passage.VocabularyWordRepository;
import com.vocablearn.core.auth.AppUserRepository;
import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.Learnable;
import com.vocablearn.exercise.dto.ExerciseAnswerDto;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseItemResultDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.ExerciseGenerator;
import com.vocablearn.exercise.engine.ExerciseGeneratorFactory;
import com.vocablearn.exercise.engine.ExerciseGrader;
import com.vocablearn.exercise.engine.ExerciseGraderFactory;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ItemOutcome;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ExerciseServiceImplTest {

	@Mock
	private VocabularyWordRepository vocabularyWordRepository;

	@Mock
	private PassageRepository passageRepository;

	@Mock
	private ExerciseGeneratorFactory generatorFactory;

	@Mock
	private ExerciseGraderFactory graderFactory;

	@Mock
	private ExerciseAttemptRepository exerciseAttemptRepository;

	@Mock
	private AnswerPublisher answerPublisher;

	@Mock
	private AppUserRepository appUserRepository;

	@Mock
	private ExerciseGenerator generator;

	@Mock
	private ExerciseGrader grader;

	@InjectMocks
	private ExerciseServiceImpl exerciseService;

	private VocabularyWord word(long id) {
		VocabularyWord word = new VocabularyWord();
		word.setId(id);
		word.setEnglishTerm("term" + id);
		word.setTurkishMeaning("anlam" + id);
		return word;
	}

	@Test
	void generate_delegatesToGeneratorFactory() {
		List<VocabularyWord> words = List.of(word(1L), word(2L));
		ExerciseDto expected = ExerciseDto.ofItems("MULTIPLE_CHOICE", List.of());
		when(vocabularyWordRepository.findByPassageIdOrderByOrderIndexAsc(5L)).thenReturn(words);
		when(generatorFactory.get(ExerciseType.MULTIPLE_CHOICE)).thenReturn(generator);
		when(generator.generate(List.<Learnable>copyOf(words))).thenReturn(expected);

		ExerciseDto result = exerciseService.generate(5L, ExerciseType.MULTIPLE_CHOICE);

		assertThat(result).isSameAs(expected);
	}

	@Test
	void submit_savesAttemptAndPublishesAnsweredEvent() {
		VocabularyWord word1 = word(1L);
		List<VocabularyWord> words = List.of(word1);
		Passage passage = new Passage();
		passage.setId(5L);
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(List.of(), List.of(), List.of());
		ExerciseResultDto result = new ExerciseResultDto(
				1, 1, 100, List.of(new ExerciseItemResultDto("1", true, "1")));

		when(vocabularyWordRepository.findByPassageIdOrderByOrderIndexAsc(5L)).thenReturn(words);
		when(graderFactory.get(ExerciseType.MULTIPLE_CHOICE)).thenReturn(grader);
		when(grader.grade(List.<Learnable>copyOf(words), submission)).thenReturn(result);
		when(passageRepository.findById(5L)).thenReturn(Optional.of(passage));

		ExerciseResultDto actual = exerciseService.submit(7L, 5L, ExerciseType.MULTIPLE_CHOICE, submission);

		assertThat(actual).isSameAs(result);
		verify(exerciseAttemptRepository).save(any());

		assertThat(publishedOutcomes(ExerciseType.MULTIPLE_CHOICE)).containsExactly(new ItemOutcome(
				"vocab:1", List.of("vocab.passage.5"), new ConceptRef("vocab:1", "vocab.passage.5"), true, null, null));
	}

	@Test
	void submit_publishesIncorrectOutcome() {
		VocabularyWord word1 = word(1L);
		List<VocabularyWord> words = List.of(word1);
		Passage passage = new Passage();
		passage.setId(5L);
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(List.of(), List.of(), List.of());
		ExerciseResultDto result = new ExerciseResultDto(
				0, 1, 0, List.of(new ExerciseItemResultDto("1", false, "1")));

		when(vocabularyWordRepository.findByPassageIdOrderByOrderIndexAsc(5L)).thenReturn(words);
		when(graderFactory.get(ExerciseType.FILL_BLANK)).thenReturn(grader);
		when(grader.grade(List.<Learnable>copyOf(words), submission)).thenReturn(result);
		when(passageRepository.findById(5L)).thenReturn(Optional.of(passage));

		exerciseService.submit(7L, 5L, ExerciseType.FILL_BLANK, submission);

		assertThat(publishedOutcomes(ExerciseType.FILL_BLANK)).containsExactly(new ItemOutcome(
				"vocab:1", List.of("vocab.passage.5"), new ConceptRef("vocab:1", "vocab.passage.5"), false, null, null));
	}

	@Test
	void submit_itemResultWithUnknownItemId_publishesNothing() {
		List<VocabularyWord> words = List.of(word(1L));
		Passage passage = new Passage();
		passage.setId(5L);
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(List.of(), List.of(), List.of());
		ExerciseResultDto result = new ExerciseResultDto(
				0, 1, 0, List.of(new ExerciseItemResultDto("does-not-exist", false, "x")));

		when(vocabularyWordRepository.findByPassageIdOrderByOrderIndexAsc(5L)).thenReturn(words);
		when(graderFactory.get(ExerciseType.MATCHING)).thenReturn(grader);
		when(grader.grade(List.<Learnable>copyOf(words), submission)).thenReturn(result);
		when(passageRepository.findById(5L)).thenReturn(Optional.of(passage));

		exerciseService.submit(7L, 5L, ExerciseType.MATCHING, submission);

		assertThat(publishedOutcomes(ExerciseType.MATCHING)).isEmpty();
	}

	@Test
	void submit_wrongMultipleChoice_reportsThePickedItemAsConfusion() {
		List<VocabularyWord> items = List.of(word(1L), word(2L));
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(
				List.of(new ExerciseAnswerDto("1", "2")), List.of(), List.of());
		ExerciseResultDto result = new ExerciseResultDto(
				0, 1, 0, List.of(new ExerciseItemResultDto("1", false, "1")));

		when(vocabularyWordRepository.findByPassageIdOrderByOrderIndexAsc(5L)).thenReturn(items);
		when(graderFactory.get(ExerciseType.MULTIPLE_CHOICE)).thenReturn(grader);
		when(grader.grade(List.<Learnable>copyOf(items), submission)).thenReturn(result);
		when(passageRepository.findById(5L)).thenReturn(Optional.of(passageWithId(5L)));

		exerciseService.submit(7L, 5L, ExerciseType.MULTIPLE_CHOICE, submission);

		assertThat(publishedOutcomes(ExerciseType.MULTIPLE_CHOICE)).containsExactly(new ItemOutcome(
				"vocab:1", List.of("vocab.passage.5"), new ConceptRef("vocab:1", "vocab.passage.5"), false,
				new ConceptRef("vocab:2", "vocab.passage.5"), "2"));
	}

	@SuppressWarnings("unchecked")
	private List<ItemOutcome> publishedOutcomes(ExerciseType type) {
		ArgumentCaptor<List<ItemOutcome>> captor = ArgumentCaptor.forClass(List.class);
		verify(answerPublisher).publish(eq(7L), eq(AnswerSource.PASSAGE_VOCAB), eq(type), captor.capture());
		return captor.getValue();
	}
	private static Passage passageWithId(long id) {
		Passage passage = new Passage();
		passage.setId(id);
		return passage;
	}
}
