package com.vocablearn.analysis;

import com.vocablearn.content.conjunction.ConjunctionEntryRepository;
import com.vocablearn.content.passage.VocabularyWordRepository;
import com.vocablearn.core.auth.AppUserRepository;
import com.vocablearn.exercise.event.ExerciseAnsweredEvent;
import com.vocablearn.exercise.event.ItemOutcome;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Aşama 2 giriş noktası: egzersiz modülünün yayınladığı her cevap olayını
 * dinler ve kullanıcının kelime / bağlaç bazında doğru-yanlış sayaçlarını
 * günceller. Hata analizi ve zayıflık skorlama bu sınıfın yanına eklenecek.
 *
 * <p>Senkron dinleyici: aynı transaction içinde çalışır, yani davranış
 * eskiden egzersiz servisinin içinde yapılan güncellemeyle birebir aynıdır.
 */
@Component
@AnalysisModule
@RequiredArgsConstructor
public class MasteryUpdater {

	private final WordMasteryRepository wordMasteryRepository;
	private final ConjunctionMasteryRepository conjunctionMasteryRepository;
	private final VocabularyWordRepository vocabularyWordRepository;
	private final ConjunctionEntryRepository conjunctionEntryRepository;
	private final AppUserRepository appUserRepository;

	@EventListener
	public void onExerciseAnswered(ExerciseAnsweredEvent event) {
		for (ItemOutcome outcome : event.outcomes()) {
			switch (event.kind()) {
				case VOCABULARY_WORD -> updateWord(event.userId(), outcome);
				case CONJUNCTION_ENTRY -> updateConjunction(event.userId(), outcome);
			}
		}
	}

	private void updateWord(Long userId, ItemOutcome outcome) {
		WordMastery mastery = wordMasteryRepository.findByUserIdAndVocabularyWordId(userId, outcome.itemId())
				.orElseGet(() -> {
					WordMastery created = new WordMastery();
					created.setUser(appUserRepository.getReferenceById(userId));
					created.setVocabularyWord(vocabularyWordRepository.getReferenceById(outcome.itemId()));
					return created;
				});
		if (outcome.correct()) {
			mastery.setCorrectCount(mastery.getCorrectCount() + 1);
		} else {
			mastery.setIncorrectCount(mastery.getIncorrectCount() + 1);
		}
		mastery.setLastPracticedAt(Instant.now());
		wordMasteryRepository.save(mastery);
	}

	private void updateConjunction(Long userId, ItemOutcome outcome) {
		ConjunctionMastery mastery = conjunctionMasteryRepository
				.findByUserIdAndConjunctionEntryId(userId, outcome.itemId())
				.orElseGet(() -> {
					ConjunctionMastery created = new ConjunctionMastery();
					created.setUser(appUserRepository.getReferenceById(userId));
					created.setConjunctionEntry(conjunctionEntryRepository.getReferenceById(outcome.itemId()));
					return created;
				});
		if (outcome.correct()) {
			mastery.setCorrectCount(mastery.getCorrectCount() + 1);
		} else {
			mastery.setIncorrectCount(mastery.getIncorrectCount() + 1);
		}
		mastery.setLastPracticedAt(Instant.now());
		conjunctionMasteryRepository.save(mastery);
	}
}
