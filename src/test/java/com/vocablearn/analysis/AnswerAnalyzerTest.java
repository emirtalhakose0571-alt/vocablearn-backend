package com.vocablearn.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ExerciseAnsweredEvent;
import com.vocablearn.exercise.event.ItemOutcome;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AnswerAnalyzerTest {

	private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

	@Mock
	private AnswerLogRepository answerLogRepository;

	@Mock
	private UserSkillStateRepository skillStateRepository;

	@Mock
	private UserConceptStateRepository conceptStateRepository;

	@Mock
	private UserConfusionRepository confusionRepository;

	@Mock
	private UserAnswerLock userAnswerLock;

	@InjectMocks
	private AnswerAnalyzer analyzer;

	/** In-memory stand-ins for the tables, so rows saved earlier in the same event are found again. */
	private final Map<String, UserSkillState> skills = new HashMap<>();
	private final Map<String, UserConceptState> concepts = new HashMap<>();
	private final List<UserConfusion> confusions = new ArrayList<>();

	@BeforeEach
	void wireFakeTables() {
		when(skillStateRepository.findByUserIdAndSkillKey(anyLong(), anyString()))
				.thenAnswer(inv -> Optional.ofNullable(skills.get(inv.<String>getArgument(1))));
		when(skillStateRepository.save(any())).thenAnswer(inv -> {
			UserSkillState s = inv.getArgument(0);
			skills.put(s.getSkillKey(), s);
			return s;
		});
		when(conceptStateRepository.findByUserIdAndConceptKey(anyLong(), anyString()))
				.thenAnswer(inv -> Optional.ofNullable(concepts.get(inv.<String>getArgument(1))));
		when(conceptStateRepository.save(any())).thenAnswer(inv -> {
			UserConceptState s = inv.getArgument(0);
			concepts.put(s.getConceptKey(), s);
			return s;
		});
		when(confusionRepository.findByUserIdAndExpectedKeyAndChosenKey(anyLong(), anyString(), anyString()))
				.thenAnswer(inv -> confusions.stream()
						.filter(c -> c.getExpectedKey().equals(inv.getArgument(1)) && c.getChosenKey().equals(inv.getArgument(2)))
						.findFirst());
		when(confusionRepository.save(any())).thenAnswer(inv -> {
			UserConfusion c = inv.getArgument(0);
			if (!confusions.contains(c)) {
				confusions.add(c);
			}
			return c;
		});
	}

	private void answer(AnswerSource source, ItemOutcome... outcomes) {
		analyzer.onExerciseAnswered(new ExerciseAnsweredEvent(7L, source, ExerciseType.MULTIPLE_CHOICE, NOW, List.of(outcomes)));
	}

	@Test
	void correctVocabAnswer_updatesConceptLeafAndRootAndLogs() {
		ConceptRef word = new ConceptRef("vocab:412", "vocab.passage.12");
		answer(AnswerSource.PASSAGE_VOCAB, new ItemOutcome("vocab:412", List.of("vocab.passage.12"), word, true, null, "412"));

		assertThat(concepts.get("vocab:412").getCorrectCount()).isEqualTo(1);
		assertThat(concepts.get("vocab:412").getKind()).isEqualTo("vocab");
		assertThat(concepts.get("vocab:412").getReps()).isEqualTo(1);
		assertThat(skills).containsOnlyKeys("vocab.passage.12", "vocab.passage", "vocab");
		assertThat(skills.get("vocab").getAttempts()).isEqualTo(1);
		assertThat(confusions).isEmpty();

		ArgumentCaptor<AnswerLog> log = ArgumentCaptor.forClass(AnswerLog.class);
		verify(answerLogRepository).save(log.capture());
		assertThat(log.getValue().getItemRef()).isEqualTo("vocab:412");
		assertThat(log.getValue().getSource()).isEqualTo("PASSAGE_VOCAB");
		assertThat(log.getValue().isCorrect()).isTrue();
	}

	@Test
	void wrongAnswerWithPickedConcept_recordsConfusionAndCollateral() {
		ConceptRef despite = new ConceptRef("conj:17", "conj.cat.3");
		ConceptRef becauseOf = new ConceptRef("conj:4", "conj.cat.8");
		answer(AnswerSource.CONJUNCTION_CATEGORY_QUIZ,
				new ItemOutcome("conj:17", List.of("conj.cat.3"), despite, false, becauseOf, "4"));

		UserConceptState expected = concepts.get("conj:17");
		assertThat(expected.getIncorrectCount()).isEqualTo(1);
		assertThat(expected.getWeaknessScore()).isGreaterThan(0.43);

		UserConceptState picked = concepts.get("conj:4");
		assertThat(picked.getAttempts()).isZero();
		assertThat(picked.getIncorrectCount()).isZero();
		assertThat(picked.getWeaknessScore()).isGreaterThan(WeaknessParams.PRIOR_MEAN);
		assertThat(picked.getDueAt()).isNotNull();

		assertThat(skills.get("conj.cat.3").getAttempts()).isEqualTo(1);
		assertThat(skills.get("conj.cat.8").getAttempts()).isZero(); // collateral only
		assertThat(skills.get("conj").getAttempts()).isEqualTo(1); // root counted once at full weight

		assertThat(confusions).hasSize(1);
		assertThat(confusions.get(0).getExpectedKey()).isEqualTo("conj:17");
		assertThat(confusions.get(0).getChosenKey()).isEqualTo("conj:4");
		assertThat(confusions.get(0).getHitCount()).isEqualTo(1);
		assertThat(confusions.get(0).getKind()).isEqualTo("conj");

		answer(AnswerSource.CONJUNCTION_CATEGORY_QUIZ,
				new ItemOutcome("conj:17", List.of("conj.cat.3"), despite, false, becauseOf, "4"));
		assertThat(confusions).hasSize(1);
		assertThat(confusions.get(0).getHitCount()).isEqualTo(2);
	}

	@Test
	void voiceOnlyMistake_doesNotPenaliseTheTenseTheUserGotRight() {
		ConceptRef expected = new ConceptRef("form:simple_past_passive", "grammar.tense.simple_past");
		ConceptRef picked = new ConceptRef("form:simple_past", "grammar.tense.simple_past");
		answer(AnswerSource.EXAM_QUIZ,
				new ItemOutcome("quizq:9#1", List.of("grammar.passive"), expected, false, picked, "B"));

		assertThat(skills.get("grammar.passive").getIncorrectCount()).isEqualTo(1);
		assertThat(skills).doesNotContainKey("grammar.tense.simple_past");
		assertThat(skills).doesNotContainKey("grammar.tense");
		verify(userAnswerLock).lock(7L);
	}

	@Test
	void twoSkillsUnderOneParent_updateTheParentOnce() {
		answer(AnswerSource.EXAM_QUIZ, new ItemOutcome("quizq:5#1",
				List.of("grammar.tense.past_perfect", "grammar.passive"), null, false, null, "B"));

		assertThat(skills).containsOnlyKeys("grammar.tense.past_perfect", "grammar.tense", "grammar.passive", "grammar");
		assertThat(skills.get("grammar").getAttempts()).isEqualTo(1);
		assertThat(skills.get("grammar.passive").getIncorrectCount()).isEqualTo(1);
	}

	@Test
	void outcomeWithoutConcept_touchesOnlySkillsAndLog() {
		answer(AnswerSource.PASSAGE_QUESTION, new ItemOutcome("cq:55", List.of("reading.detail"), null, true, null, "2"));

		assertThat(concepts).isEmpty();
		assertThat(skills).containsOnlyKeys("reading.detail", "reading");
		verify(conceptStateRepository, never()).save(any());
		verify(answerLogRepository).save(any());
	}
}
