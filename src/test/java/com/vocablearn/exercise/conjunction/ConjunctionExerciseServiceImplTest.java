package com.vocablearn.exercise.conjunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vocablearn.content.conjunction.ConjunctionCategory;
import com.vocablearn.content.conjunction.ConjunctionCategoryRepository;
import com.vocablearn.content.conjunction.ConjunctionEntry;
import com.vocablearn.content.conjunction.ConjunctionEntryRepository;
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
class ConjunctionExerciseServiceImplTest {

	@Mock
	private ConjunctionEntryRepository conjunctionEntryRepository;

	@Mock
	private ConjunctionCategoryRepository conjunctionCategoryRepository;

	@Mock
	private ExerciseGeneratorFactory generatorFactory;

	@Mock
	private ExerciseGraderFactory graderFactory;

	@Mock
	private ConjunctionExerciseAttemptRepository conjunctionExerciseAttemptRepository;

	@Mock
	private AnswerPublisher answerPublisher;

	@Mock
	private AppUserRepository appUserRepository;

	@Mock
	private ExerciseGenerator generator;

	@Mock
	private ExerciseGrader grader;

	@InjectMocks
	private ConjunctionExerciseServiceImpl exerciseService;

	private ConjunctionEntry entry(long id) {
		ConjunctionEntry entry = new ConjunctionEntry();
		entry.setId(id);
		entry.setEnglishTerm("term" + id);
		entry.setTurkishMeaning("anlam" + id);
		return entry;
	}

	@Test
	void generate_delegatesToGeneratorFactory() {
		List<ConjunctionEntry> entries = List.of(entry(1L), entry(2L));
		ExerciseDto expected = ExerciseDto.ofItems("MULTIPLE_CHOICE", List.of());
		when(conjunctionEntryRepository.findByCategoryIdOrderByOrderIndexAsc(5L)).thenReturn(entries);
		when(generatorFactory.get(ExerciseType.MULTIPLE_CHOICE)).thenReturn(generator);
		when(generator.generate(List.<Learnable>copyOf(entries))).thenReturn(expected);

		ExerciseDto result = exerciseService.generate(5L, ExerciseType.MULTIPLE_CHOICE);

		assertThat(result).isSameAs(expected);
	}

	@Test
	void submit_savesAttemptAndPublishesAnsweredEvent() {
		ConjunctionEntry entry1 = entry(1L);
		List<ConjunctionEntry> entries = List.of(entry1);
		ConjunctionCategory category = new ConjunctionCategory();
		category.setId(5L);
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(List.of(), List.of(), List.of());
		ExerciseResultDto result = new ExerciseResultDto(
				1, 1, 100, List.of(new ExerciseItemResultDto("1", true, "1")));

		when(conjunctionEntryRepository.findByCategoryIdOrderByOrderIndexAsc(5L)).thenReturn(entries);
		when(graderFactory.get(ExerciseType.MULTIPLE_CHOICE)).thenReturn(grader);
		when(grader.grade(List.<Learnable>copyOf(entries), submission)).thenReturn(result);
		when(conjunctionCategoryRepository.findById(5L)).thenReturn(Optional.of(category));

		ExerciseResultDto actual = exerciseService.submit(7L, 5L, ExerciseType.MULTIPLE_CHOICE, submission);

		assertThat(actual).isSameAs(result);
		verify(conjunctionExerciseAttemptRepository).save(any());

		assertThat(publishedOutcomes(ExerciseType.MULTIPLE_CHOICE)).containsExactly(new ItemOutcome(
				"conj:1", List.of("conj.cat.5"), new ConceptRef("conj:1", "conj.cat.5"), true, null, null));
	}

	@Test
	void submit_publishesIncorrectOutcome() {
		ConjunctionEntry entry1 = entry(1L);
		List<ConjunctionEntry> entries = List.of(entry1);
		ConjunctionCategory category = new ConjunctionCategory();
		category.setId(5L);
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(List.of(), List.of(), List.of());
		ExerciseResultDto result = new ExerciseResultDto(
				0, 1, 0, List.of(new ExerciseItemResultDto("1", false, "1")));

		when(conjunctionEntryRepository.findByCategoryIdOrderByOrderIndexAsc(5L)).thenReturn(entries);
		when(graderFactory.get(ExerciseType.FILL_BLANK)).thenReturn(grader);
		when(grader.grade(List.<Learnable>copyOf(entries), submission)).thenReturn(result);
		when(conjunctionCategoryRepository.findById(5L)).thenReturn(Optional.of(category));

		exerciseService.submit(7L, 5L, ExerciseType.FILL_BLANK, submission);

		assertThat(publishedOutcomes(ExerciseType.FILL_BLANK)).containsExactly(new ItemOutcome(
				"conj:1", List.of("conj.cat.5"), new ConceptRef("conj:1", "conj.cat.5"), false, null, null));
	}

	@Test
	void submit_itemResultWithUnknownItemId_publishesNothing() {
		List<ConjunctionEntry> entries = List.of(entry(1L));
		ConjunctionCategory category = new ConjunctionCategory();
		category.setId(5L);
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(List.of(), List.of(), List.of());
		ExerciseResultDto result = new ExerciseResultDto(
				0, 1, 0, List.of(new ExerciseItemResultDto("does-not-exist", false, "x")));

		when(conjunctionEntryRepository.findByCategoryIdOrderByOrderIndexAsc(5L)).thenReturn(entries);
		when(graderFactory.get(ExerciseType.MATCHING)).thenReturn(grader);
		when(grader.grade(List.<Learnable>copyOf(entries), submission)).thenReturn(result);
		when(conjunctionCategoryRepository.findById(5L)).thenReturn(Optional.of(category));

		exerciseService.submit(7L, 5L, ExerciseType.MATCHING, submission);

		assertThat(publishedOutcomes(ExerciseType.MATCHING)).isEmpty();
	}

	@Test
	void submit_wrongMultipleChoice_reportsThePickedItemAsConfusion() {
		List<ConjunctionEntry> items = List.of(entry(1L), entry(2L));
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(
				List.of(new ExerciseAnswerDto("1", "2")), List.of(), List.of());
		ExerciseResultDto result = new ExerciseResultDto(
				0, 1, 0, List.of(new ExerciseItemResultDto("1", false, "1")));

		when(conjunctionEntryRepository.findByCategoryIdOrderByOrderIndexAsc(5L)).thenReturn(items);
		when(graderFactory.get(ExerciseType.MULTIPLE_CHOICE)).thenReturn(grader);
		when(grader.grade(List.<Learnable>copyOf(items), submission)).thenReturn(result);
		when(conjunctionCategoryRepository.findById(5L)).thenReturn(Optional.of(categoryWithId(5L)));

		exerciseService.submit(7L, 5L, ExerciseType.MULTIPLE_CHOICE, submission);

		assertThat(publishedOutcomes(ExerciseType.MULTIPLE_CHOICE)).containsExactly(new ItemOutcome(
				"conj:1", List.of("conj.cat.5"), new ConceptRef("conj:1", "conj.cat.5"), false,
				new ConceptRef("conj:2", "conj.cat.5"), "2"));
	}

	@SuppressWarnings("unchecked")
	private List<ItemOutcome> publishedOutcomes(ExerciseType type) {
		ArgumentCaptor<List<ItemOutcome>> captor = ArgumentCaptor.forClass(List.class);
		verify(answerPublisher).publish(eq(7L), eq(AnswerSource.CONJUNCTION_EXERCISE), eq(type), captor.capture());
		return captor.getValue();
	}
	private static ConjunctionCategory categoryWithId(long id) {
		ConjunctionCategory category = new ConjunctionCategory();
		category.setId(id);
		return category;
	}
}
