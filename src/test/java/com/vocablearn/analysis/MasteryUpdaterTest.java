package com.vocablearn.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vocablearn.content.conjunction.ConjunctionEntry;
import com.vocablearn.content.conjunction.ConjunctionEntryRepository;
import com.vocablearn.content.passage.VocabularyWord;
import com.vocablearn.content.passage.VocabularyWordRepository;
import com.vocablearn.core.auth.AppUserRepository;
import com.vocablearn.core.learning.ExerciseType;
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

@ExtendWith(MockitoExtension.class)
class MasteryUpdaterTest {

	@Mock
	private WordMasteryRepository wordMasteryRepository;

	@Mock
	private ConjunctionMasteryRepository conjunctionMasteryRepository;

	@Mock
	private VocabularyWordRepository vocabularyWordRepository;

	@Mock
	private ConjunctionEntryRepository conjunctionEntryRepository;

	@Mock
	private AppUserRepository appUserRepository;

	@InjectMocks
	private MasteryUpdater masteryUpdater;

	private static ExerciseAnsweredEvent event(LearnableKind kind, boolean correct) {
		return new ExerciseAnsweredEvent(7L, kind, ExerciseType.MULTIPLE_CHOICE, List.of(new ItemOutcome(1L, correct)));
	}

	@Test
	void correctWordAnswer_createsNewMastery() {
		VocabularyWord word = new VocabularyWord();
		when(wordMasteryRepository.findByUserIdAndVocabularyWordId(7L, 1L)).thenReturn(Optional.empty());
		when(vocabularyWordRepository.getReferenceById(1L)).thenReturn(word);

		masteryUpdater.onExerciseAnswered(event(LearnableKind.VOCABULARY_WORD, true));

		ArgumentCaptor<WordMastery> captor = ArgumentCaptor.forClass(WordMastery.class);
		verify(wordMasteryRepository).save(captor.capture());
		assertThat(captor.getValue().getCorrectCount()).isEqualTo(1);
		assertThat(captor.getValue().getIncorrectCount()).isEqualTo(0);
		assertThat(captor.getValue().getVocabularyWord()).isSameAs(word);
	}

	@Test
	void wrongWordAnswer_incrementsExistingMastery() {
		WordMastery existing = new WordMastery();
		existing.setCorrectCount(2);
		existing.setIncorrectCount(1);
		when(wordMasteryRepository.findByUserIdAndVocabularyWordId(7L, 1L)).thenReturn(Optional.of(existing));

		masteryUpdater.onExerciseAnswered(event(LearnableKind.VOCABULARY_WORD, false));

		assertThat(existing.getCorrectCount()).isEqualTo(2);
		assertThat(existing.getIncorrectCount()).isEqualTo(2);
		verify(wordMasteryRepository).save(existing);
	}

	@Test
	void correctConjunctionAnswer_createsNewMastery() {
		ConjunctionEntry entry = new ConjunctionEntry();
		when(conjunctionMasteryRepository.findByUserIdAndConjunctionEntryId(7L, 1L)).thenReturn(Optional.empty());
		when(conjunctionEntryRepository.getReferenceById(1L)).thenReturn(entry);

		masteryUpdater.onExerciseAnswered(event(LearnableKind.CONJUNCTION_ENTRY, true));

		ArgumentCaptor<ConjunctionMastery> captor = ArgumentCaptor.forClass(ConjunctionMastery.class);
		verify(conjunctionMasteryRepository).save(captor.capture());
		assertThat(captor.getValue().getCorrectCount()).isEqualTo(1);
		assertThat(captor.getValue().getConjunctionEntry()).isSameAs(entry);
	}

	@Test
	void wrongConjunctionAnswer_incrementsExistingMastery() {
		ConjunctionMastery existing = new ConjunctionMastery();
		existing.setCorrectCount(2);
		existing.setIncorrectCount(1);
		when(conjunctionMasteryRepository.findByUserIdAndConjunctionEntryId(7L, 1L)).thenReturn(Optional.of(existing));

		masteryUpdater.onExerciseAnswered(event(LearnableKind.CONJUNCTION_ENTRY, false));

		assertThat(existing.getIncorrectCount()).isEqualTo(2);
		verify(conjunctionMasteryRepository).save(existing);
	}
}
