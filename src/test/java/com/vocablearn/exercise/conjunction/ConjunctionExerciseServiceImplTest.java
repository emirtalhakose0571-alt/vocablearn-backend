package com.vocablearn.exercise.conjunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseItemResultDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.ExerciseGenerator;
import com.vocablearn.exercise.engine.ExerciseGeneratorFactory;
import com.vocablearn.exercise.engine.ExerciseGrader;
import com.vocablearn.exercise.engine.ExerciseGraderFactory;
import com.vocablearn.exercise.event.ExerciseAnsweredEvent;
import com.vocablearn.exercise.event.ItemOutcome;
import com.vocablearn.exercise.event.LearnableKind;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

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
	private ApplicationEventPublisher eventPublisher;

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

		ArgumentCaptor<ExerciseAnsweredEvent> eventCaptor = ArgumentCaptor.forClass(ExerciseAnsweredEvent.class);
		verify(eventPublisher).publishEvent(eventCaptor.capture());
		ExerciseAnsweredEvent event = eventCaptor.getValue();
		assertThat(event.userId()).isEqualTo(7L);
		assertThat(event.kind()).isEqualTo(LearnableKind.CONJUNCTION_ENTRY);
		assertThat(event.exerciseType()).isEqualTo(ExerciseType.MULTIPLE_CHOICE);
		assertThat(event.outcomes()).containsExactly(new ItemOutcome(1L, true));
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

		ArgumentCaptor<ExerciseAnsweredEvent> eventCaptor = ArgumentCaptor.forClass(ExerciseAnsweredEvent.class);
		verify(eventPublisher).publishEvent(eventCaptor.capture());
		assertThat(eventCaptor.getValue().outcomes()).containsExactly(new ItemOutcome(1L, false));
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

		verify(eventPublisher, never()).publishEvent(any());
	}
}
