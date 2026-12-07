package com.vocablearn.analysis;

import com.vocablearn.content.conjunction.ConjunctionEntry;
import com.vocablearn.content.conjunction.ConjunctionEntryRepository;
import com.vocablearn.content.modal.ModalEntry;
import com.vocablearn.content.modal.ModalEntryRepository;
import com.vocablearn.content.passage.VocabularyWord;
import com.vocablearn.content.passage.VocabularyWordRepository;
import com.vocablearn.core.learning.ConceptKeys;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Display text (term + meaning) for concept keys, loaded in one batch per kind. */
@Component
@AnalysisModule
@RequiredArgsConstructor
public class ConceptCatalog {

	public record ConceptLabel(String term, String meaning) {
	}

	private static final Map<String, String> FORM_LABELS = Map.ofEntries(
			Map.entry("to_v1", "to + V1"),
			Map.entry("to_be_ving", "to be + Ving"),
			Map.entry("to_have_v3", "to have + V3"),
			Map.entry("to_be_v3", "to be + V3"),
			Map.entry("to_be_being_v3", "to be being + V3"),
			Map.entry("to_have_been_v3", "to have been + V3"),
			Map.entry("ving", "Ving (gerund)"),
			Map.entry("having_v3", "having + V3"),
			Map.entry("being_v3", "being + V3"),
			Map.entry("having_been_v3", "having been + V3"),
			Map.entry("modal_v1", "modal + V1"),
			Map.entry("modal_bare", "modal (fiilsiz)"),
			Map.entry("modal_be_ving", "modal + be + Ving"),
			Map.entry("modal_be_v3", "modal + be + V3"),
			Map.entry("modal_be_being_v3", "modal + be being + V3"),
			Map.entry("modal_have_v3", "modal + have + V3"),
			Map.entry("modal_have_been_ving", "modal + have been + Ving"),
			Map.entry("modal_have_been_v3", "modal + have been + V3"),
			Map.entry("simple_present", "Simple Present"),
			Map.entry("simple_present_passive", "am/is/are + V3"),
			Map.entry("simple_present_or_past", "Simple Present/Past (V1=V2)"),
			Map.entry("simple_past", "Simple Past"),
			Map.entry("simple_past_passive", "was/were + V3"),
			Map.entry("present_continuous", "am/is/are + Ving"),
			Map.entry("present_continuous_passive", "am/is/are being + V3"),
			Map.entry("past_continuous", "was/were + Ving"),
			Map.entry("past_continuous_passive", "was/were being + V3"),
			Map.entry("present_perfect", "has/have + V3"),
			Map.entry("present_perfect_passive", "has/have been + V3"),
			Map.entry("present_perfect_continuous", "has/have been + Ving"),
			Map.entry("past_perfect", "had + V3"),
			Map.entry("past_perfect_passive", "had been + V3"),
			Map.entry("past_perfect_continuous", "had been + Ving"),
			Map.entry("future_simple", "will + V1"),
			Map.entry("future_passive", "will be + V3"),
			Map.entry("future_continuous", "will be + Ving"),
			Map.entry("future_perfect", "will have + V3"),
			Map.entry("future_perfect_passive", "will have been + V3"),
			Map.entry("future_perfect_continuous", "will have been + Ving"));

	private final VocabularyWordRepository vocabularyWordRepository;
	private final ConjunctionEntryRepository conjunctionEntryRepository;
	private final ModalEntryRepository modalEntryRepository;

	public Map<String, ConceptLabel> labels(Collection<String> conceptKeys) {
		Set<Long> vocabIds = new HashSet<>();
		Set<Long> conjIds = new HashSet<>();
		Set<Long> modalIds = new HashSet<>();
		for (String key : conceptKeys) {
			Long id = ConceptKeys.idOf(key);
			if (id == null) {
				continue;
			}
			switch (ConceptKeys.kindOf(key)) {
				case ConceptKeys.VOCAB -> vocabIds.add(id);
				case ConceptKeys.CONJUNCTION -> conjIds.add(id);
				case ConceptKeys.MODAL -> modalIds.add(id);
				default -> {
				}
			}
		}
		Map<String, ConceptLabel> labels = new HashMap<>();
		for (VocabularyWord w : vocabularyWordRepository.findAllById(vocabIds)) {
			labels.put(ConceptKeys.vocab(w.getId()), new ConceptLabel(w.getEnglishTerm(), w.getTurkishMeaning()));
		}
		for (ConjunctionEntry e : conjunctionEntryRepository.findAllById(conjIds)) {
			labels.put(ConceptKeys.conjunction(e.getId()), new ConceptLabel(e.getEnglishTerm(), e.getTurkishMeaning()));
		}
		for (ModalEntry e : modalEntryRepository.findAllById(modalIds)) {
			labels.put(ConceptKeys.modal(e.getId()), new ConceptLabel(e.getEnglishTerm(), e.getTurkishMeaning()));
		}
		for (String key : conceptKeys) {
			if (labels.containsKey(key)) {
				continue;
			}
			String ref = key.substring(key.indexOf(':') + 1);
			String kind = ConceptKeys.kindOf(key);
			if (ConceptKeys.FORM.equals(kind)) {
				labels.put(key, new ConceptLabel(FORM_LABELS.getOrDefault(ref, ref), null));
			} else if (ConceptKeys.MODAL_WORD.equals(kind)) {
				labels.put(key, new ConceptLabel(ref, null));
			} else {
				labels.put(key, new ConceptLabel(key, null));
			}
		}
		return labels;
	}
}
