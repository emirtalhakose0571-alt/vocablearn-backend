package com.vocablearn.exercise.categoryquiz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vocablearn.content.conjunction.ConjunctionCategory;
import com.vocablearn.content.conjunction.ConjunctionEntry;
import com.vocablearn.content.conjunction.ConjunctionEntryRepository;
import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.exercise.categoryquiz.IssuedQuizSupport.Graded;
import com.vocablearn.exercise.categoryquiz.IssuedQuizSupport.GradedItem;
import com.vocablearn.exercise.dto.ExerciseDto;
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

	@Mock
	private IssuedQuizSupport issuedQuizSupport;

	@InjectMocks
	private ConjunctionCategoryQuizServiceImpl service;

	@Test
	void generate_issuesTheGeneratedQuizAsASession_andClampsTheCount() {
		List<ConjunctionEntry> entries = List.of(new ConjunctionEntry());
		ExerciseDto generated = ExerciseDto.ofItems("CATEGORY_QUIZ", List.of());
		ExerciseDto issued = generated.withSession("s-1", List.of());
		when(conjunctionEntryRepository.findAll()).thenReturn(entries);
		when(categoryQuizGenerator.generate(entries, 30)).thenReturn(generated);
		when(issuedQuizSupport.issue(7L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, generated)).thenReturn(issued);

		assertThat(service.generate(7L, 5000)).isSameAs(issued);
	}

	@Test
	void submit_usesTheServerRecordOfWhatWasAsked() {
		ConjunctionEntry despite = entry(17L, 3L);
		ConjunctionEntry becauseOf = entry(4L, 8L);
		ExerciseSubmissionDto submission = new ExerciseSubmissionDto(List.of(), List.of(), List.of(), "s-1");
		ExerciseResultDto result = new ExerciseResultDto(0, 1, 0, List.of());
		when(issuedQuizSupport.grade(7L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, submission))
				.thenReturn(new Graded(result, List.of(new GradedItem("q1", 17L, 4L, false))));
		when(conjunctionEntryRepository.findAllById(Set.of(17L, 4L))).thenReturn(List.of(despite, becauseOf));

		assertThat(service.submit(7L, submission)).isSameAs(result);

		// The picked entry carries its own category.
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
