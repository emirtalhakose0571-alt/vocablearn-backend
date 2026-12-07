package com.vocablearn.exercise.categoryquiz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vocablearn.content.conjunction.ConjunctionCategory;
import com.vocablearn.content.conjunction.ConjunctionEntry;
import com.vocablearn.content.conjunction.ConjunctionEntryRepository;
import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.exercise.dto.ExerciseAnswerDto;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseItemResultDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.CategoryQuizGenerator;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ItemOutcome;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConjunctionCategoryQuizServiceImplTest {

	@Mock
	private ConjunctionEntryRepository conjunctionEntryRepository;

	@Mock
	private CategoryQuizGenerator categoryQuizGenerator;

	@Mock
	private AnswerPublisher answerPublisher;

	@InjectMocks
	private ConjunctionCategoryQuizServiceImpl service;

	@Test
	void generate_delegatesToGeneratorWithAllEntries() {
		List<ConjunctionEntry> entries = List.of(new ConjunctionEntry());
		ExerciseDto expected = ExerciseDto.ofItems("CATEGORY_QUIZ", List.of());
		when(conjunctionEntryRepository.findAll()).thenReturn(entries);
		when(categoryQuizGenerator.generate(entries, 10)).thenReturn(expected);

		ExerciseDto result = service.generate(10);

		assertThat(result).isSameAs(expected);
	}

	@Test
	void submit_delegatesToGenerator() {
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(List.of(), List.of(), List.of());
		ExerciseResultDto expected = new ExerciseResultDto(1, 1, 100, List.of());
		when(categoryQuizGenerator.grade(submission)).thenReturn(expected);

		ExerciseResultDto result = service.submit(7L, submission);

		assertThat(result).isSameAs(expected);
	}

	@Test
	void submit_wrongAnswer_tagsEachEntryWithItsOwnCategory() {
		ConjunctionEntry despite = entry(17L, 3L);
		ConjunctionEntry becauseOf = entry(4L, 8L);
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(
				List.of(new ExerciseAnswerDto("17", "4"), new ExerciseAnswerDto("999", "17")), List.of(), List.of());
		ExerciseResultDto graded = new ExerciseResultDto(0, 2, 0, List.of(
				new ExerciseItemResultDto("17", false, "17"), new ExerciseItemResultDto("999", false, "999")));
		when(categoryQuizGenerator.grade(submission)).thenReturn(graded);
		when(conjunctionEntryRepository.findAllById(Set.of(17L, 4L, 999L))).thenReturn(List.of(despite, becauseOf));

		service.submit(7L, submission);

		// The unknown item id 999 is dropped; the picked entry carries its own category.
		verify(answerPublisher).publish(7L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, ExerciseType.MULTIPLE_CHOICE, List.of(
				new ItemOutcome("conj:17", List.of("conj.cat.3"), new ConceptRef("conj:17", "conj.cat.3"), false,
						new ConceptRef("conj:4", "conj.cat.8"), "4")));
	}

	private static ConjunctionEntry entry(long id, long categoryId) {
		ConjunctionCategory category = new ConjunctionCategory();
		category.setId(categoryId);
		ConjunctionEntry entry = new ConjunctionEntry();
		entry.setId(id);
		entry.setCategory(category);
		return entry;
	}
}
