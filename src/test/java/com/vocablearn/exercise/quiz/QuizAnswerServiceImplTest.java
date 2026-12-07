package com.vocablearn.exercise.quiz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vocablearn.content.quiz.QuizQuestion;
import com.vocablearn.content.quiz.QuizQuestionRepository;
import com.vocablearn.content.quiz.QuizSet;
import com.vocablearn.content.quiz.QuizSetRepository;
import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ItemOutcome;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class QuizAnswerServiceImplTest {

	@Mock
	private QuizSetRepository quizSetRepository;

	@Mock
	private QuizQuestionRepository quizQuestionRepository;

	@Mock
	private AnswerPublisher answerPublisher;

	@InjectMocks
	private QuizAnswerServiceImpl service;

	private static QuizSet set(long id, String kind) {
		QuizSet set = new QuizSet();
		set.setId(id);
		set.setKind(kind);
		return set;
	}

	private static QuizQuestion grammarQuestion(QuizSet set, String a, String b, String correct) {
		QuizQuestion q = new QuizQuestion();
		q.setId(531L);
		q.setQuizSet(set);
		q.setOptionA(a);
		q.setOptionB(b);
		q.setOptionC("to go / going");
		q.setOptionD("went / gone");
		q.setOptionE("goes / go");
		q.setCorrectOption(correct);
		return q;
	}

	@SuppressWarnings("unchecked")
	private List<ItemOutcome> submit(QuizSet set, QuizQuestion q, String letter) {
		when(quizSetRepository.findById(set.getId())).thenReturn(Optional.of(set));
		when(quizQuestionRepository.findById(q.getId())).thenReturn(Optional.of(q));
		service.submit(7L, set.getId(), new QuizAnswerSubmissionDto(List.of(new QuizAnswerDto(q.getId(), letter))));
		ArgumentCaptor<List<ItemOutcome>> captor = ArgumentCaptor.forClass(List.class);
		verify(answerPublisher).publish(eq(7L), eq(AnswerSource.EXAM_QUIZ), isNull(), captor.capture());
		return captor.getValue();
	}

	@Test
	void grammar_onlyTheBlankWithADifferentFormIsBlamed() {
		QuizSet set = set(1L, "GRAMMAR");
		QuizQuestion q = grammarQuestion(set, "had turned / to be delivered", "had turned / delivering", "A");

		List<ItemOutcome> outcomes = submit(set, q, "B");

		assertThat(outcomes).containsExactly(
				new ItemOutcome("quizq:531#2",
						List.of("grammar.gerund_infinitive.infinitive", "grammar.passive"),
						new ConceptRef("form:to_be_v3", "grammar.gerund_infinitive.infinitive"), false,
						new ConceptRef("form:ving", "grammar.gerund_infinitive.gerund"), "B"),
				// the blank the user got right is credited, so a wrong answer is not all-negative evidence
				new ItemOutcome("quizq:531#1", List.of("grammar.tense.past_perfect"),
						new ConceptRef("form:past_perfect", "grammar.tense.past_perfect"), true, null, "B"));
	}

	@Test
	void grammar_sameStructureDifferentModal_isAModalWordConfusion() {
		QuizSet set = set(1L, "GRAMMAR");
		QuizQuestion q = grammarQuestion(set, "must have been", "may have been", "A");

		List<ItemOutcome> outcomes = submit(set, q, "B");

		assertThat(outcomes).containsExactly(new ItemOutcome("quizq:531#1", List.of("grammar.modal.perfect"),
				new ConceptRef("mword:must", "grammar.modal"), false,
				new ConceptRef("mword:may", "grammar.modal"), "B"));
	}

	@Test
	void grammar_noStructuralDifference_blamesEveryBlank() {
		QuizSet set = set(1L, "GRAMMAR");
		QuizQuestion q = grammarQuestion(set, "had turned / to be delivered", "had moved / to be sent", "A");

		List<ItemOutcome> outcomes = submit(set, q, "B");

		assertThat(outcomes).extracting(ItemOutcome::itemRef).containsExactly("quizq:531#1", "quizq:531#2");
		assertThat(outcomes).allSatisfy(o -> {
			assertThat(o.correct()).isFalse();
			assertThat(o.chosen()).isNull();
			assertThat(o.concept()).isNull(); // no form concept gets an SRS lapse for a difference we cannot see
		});
	}

	@Test
	void grammar_correctAnswer_creditsEveryBlank() {
		QuizSet set = set(1L, "GRAMMAR");
		QuizQuestion q = grammarQuestion(set, "had turned / to be delivered", "had turned / delivering", "A");

		List<ItemOutcome> outcomes = submit(set, q, "a");

		assertThat(outcomes).hasSize(2).allSatisfy(o -> assertThat(o.correct()).isTrue());
		assertThat(outcomes.get(1).skillKeys()).containsExactly("grammar.gerund_infinitive.infinitive", "grammar.passive");
	}

	@SuppressWarnings("unchecked")
	@Test
	void repeatedQuestion_countsOnceWithItsLastAnswer() {
		QuizSet set = set(6L, "RESTATEMENT");
		QuizQuestion q = grammarQuestion(set, "x", "y", "A");
		q.setSkillKeys("exam.restatement");
		when(quizSetRepository.findById(6L)).thenReturn(Optional.of(set));
		when(quizQuestionRepository.findById(q.getId())).thenReturn(Optional.of(q));

		QuizAnswerSubmissionResultDto result = service.submit(7L, 6L, new QuizAnswerSubmissionDto(List.of(
				new QuizAnswerDto(q.getId(), "C"), new QuizAnswerDto(q.getId(), "C"), new QuizAnswerDto(q.getId(), "A"))));

		assertThat(result.totalCount()).isEqualTo(1);
		assertThat(result.correctCount()).isEqualTo(1);
		ArgumentCaptor<List<ItemOutcome>> captor = ArgumentCaptor.forClass(List.class);
		verify(answerPublisher).publish(eq(7L), eq(AnswerSource.EXAM_QUIZ), isNull(), captor.capture());
		assertThat(captor.getValue()).hasSize(1);
	}

	@Test
	void nullAnswerOrTooManyAnswers_areRejected() {
		QuizSet set = set(6L, "RESTATEMENT");
		when(quizSetRepository.findById(6L)).thenReturn(Optional.of(set));

		List<QuizAnswerDto> withNull = new ArrayList<>();
		withNull.add(null);
		assertThatThrownBy(() -> service.submit(7L, 6L, new QuizAnswerSubmissionDto(withNull)))
				.isInstanceOf(BadRequestException.class);

		List<QuizAnswerDto> tooMany = LongStream.rangeClosed(1, QuizAnswerServiceImpl.MAX_ANSWERS + 1)
				.mapToObj(id -> new QuizAnswerDto(id, "A")).toList();
		assertThatThrownBy(() -> service.submit(7L, 6L, new QuizAnswerSubmissionDto(tooMany)))
				.isInstanceOf(BadRequestException.class);
	}

	@Test
	void otherSets_singleOutcomeForTheQuestionType() {
		QuizSet set = set(6L, "RESTATEMENT");
		QuizQuestion q = grammarQuestion(set, "x", "y", "A");
		q.setSkillKeys("exam.restatement");

		List<ItemOutcome> outcomes = submit(set, q, "C");

		assertThat(outcomes).containsExactly(
				new ItemOutcome("quizq:531#1", List.of("exam.restatement"), null, false, null, "C"));
	}

	@Test
	void questionFromAnotherSet_isRejected() {
		QuizSet set = set(1L, "GRAMMAR");
		QuizQuestion q = grammarQuestion(set(2L, "GRAMMAR"), "a", "b", "A");
		when(quizSetRepository.findById(1L)).thenReturn(Optional.of(set));
		when(quizQuestionRepository.findById(531L)).thenReturn(Optional.of(q));

		assertThatThrownBy(() -> service.submit(7L, 1L,
				new QuizAnswerSubmissionDto(List.of(new QuizAnswerDto(531L, "A")))))
				.isInstanceOf(BadRequestException.class);
	}

	@Test
	void invalidLetter_isRejected() {
		QuizSet set = set(1L, "GRAMMAR");
		QuizQuestion q = grammarQuestion(set, "a", "b", "A");
		when(quizSetRepository.findById(1L)).thenReturn(Optional.of(set));
		when(quizQuestionRepository.findById(531L)).thenReturn(Optional.of(q));

		assertThatThrownBy(() -> service.submit(7L, 1L,
				new QuizAnswerSubmissionDto(List.of(new QuizAnswerDto(531L, "F")))))
				.isInstanceOf(BadRequestException.class);
	}
}
