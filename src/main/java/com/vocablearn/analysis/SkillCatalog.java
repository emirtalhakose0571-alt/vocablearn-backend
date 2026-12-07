package com.vocablearn.analysis;

import com.vocablearn.content.conjunction.ConjunctionCategory;
import com.vocablearn.content.conjunction.ConjunctionCategoryRepository;
import com.vocablearn.content.modal.ModalCategory;
import com.vocablearn.content.modal.ModalCategoryRepository;
import com.vocablearn.content.passage.Passage;
import com.vocablearn.content.passage.PassageRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Turkish display labels for skill keys. Category / passage titles are loaded in one batch per request. */
@Component
@AnalysisModule
@RequiredArgsConstructor
public class SkillCatalog {

	private static final Map<String, String> STATIC_LABELS = Map.ofEntries(
			Map.entry("vocab", "Kelimeler"),
			Map.entry("conj", "Bağlaçlar"),
			Map.entry("modal", "Modallar"),
			Map.entry("grammar", "Dilbilgisi"),
			Map.entry("grammar.tense", "Zamanlar"),
			Map.entry("grammar.tense.simple_present", "Simple Present"),
			Map.entry("grammar.tense.simple_past", "Simple Past"),
			Map.entry("grammar.tense.present_continuous", "Present Continuous"),
			Map.entry("grammar.tense.past_continuous", "Past Continuous"),
			Map.entry("grammar.tense.present_perfect", "Present Perfect"),
			Map.entry("grammar.tense.past_perfect", "Past Perfect"),
			Map.entry("grammar.tense.present_perfect_continuous", "Present Perfect Continuous"),
			Map.entry("grammar.tense.past_perfect_continuous", "Past Perfect Continuous"),
			Map.entry("grammar.tense.future_simple", "Future Simple"),
			Map.entry("grammar.tense.future_continuous", "Future Continuous"),
			Map.entry("grammar.tense.future_perfect", "Future Perfect"),
			Map.entry("grammar.tense.future_perfect_continuous", "Future Perfect Continuous"),
			Map.entry("grammar.modal", "Modal yapılar"),
			Map.entry("grammar.modal.simple", "Modal + V1 / be"),
			Map.entry("grammar.modal.perfect", "Modal + have V3 (geçmişe yönelik)"),
			Map.entry("grammar.passive", "Edilgen yapı (Passive)"),
			Map.entry("grammar.gerund_infinitive", "Gerund & Infinitive"),
			Map.entry("grammar.gerund_infinitive.gerund", "Gerund (Ving)"),
			Map.entry("grammar.gerund_infinitive.infinitive", "Infinitive (to V1)"),
			Map.entry("reading", "Okuduğunu anlama"),
			Map.entry("reading.main_idea", "Ana fikir"),
			Map.entry("reading.detail", "Detay"),
			Map.entry("reading.vocab_in_context", "Bağlamda kelime"),
			Map.entry("exam", "Çıkmış soru tipleri"),
			Map.entry("exam.sentence_completion", "Cümle tamamlama"),
			Map.entry("exam.translation", "Çeviri"),
			Map.entry("exam.irrelevant_sentence", "Anlamı bozan cümle"),
			Map.entry("exam.paragraph_completion", "Paragraf tamamlama"),
			Map.entry("exam.restatement", "Restatement"));

	private final ConjunctionCategoryRepository conjunctionCategoryRepository;
	private final ModalCategoryRepository modalCategoryRepository;
	private final PassageRepository passageRepository;

	/** Labels for the given keys; a key whose content is gone falls back to itself. */
	public Map<String, String> labels(Collection<String> skillKeys) {
		Set<Long> conjIds = new HashSet<>();
		Set<Long> modalIds = new HashSet<>();
		Set<Long> passageIds = new HashSet<>();
		for (String key : skillKeys) {
			collectId(key, "conj.cat.", conjIds);
			collectId(key, "modal.cat.", modalIds);
			collectId(key, "vocab.passage.", passageIds);
		}
		Map<Long, String> conjTitles = new HashMap<>();
		for (ConjunctionCategory c : conjunctionCategoryRepository.findAllById(conjIds)) {
			conjTitles.put(c.getId(), c.getTitle());
		}
		Map<Long, String> modalTitles = new HashMap<>();
		for (ModalCategory c : modalCategoryRepository.findAllById(modalIds)) {
			modalTitles.put(c.getId(), c.getTitle());
		}
		Map<Long, String> passageTitles = new HashMap<>();
		for (Passage p : passageRepository.findAllById(passageIds)) {
			passageTitles.put(p.getId(), p.getTitle());
		}

		Map<String, String> labels = new HashMap<>();
		for (String key : skillKeys) {
			String label = STATIC_LABELS.get(key);
			if (label == null) {
				label = lookup(key, "conj.cat.", conjTitles, "");
			}
			if (label == null) {
				label = lookup(key, "modal.cat.", modalTitles, "");
			}
			if (label == null) {
				label = lookup(key, "vocab.passage.", passageTitles, "Kelime · ");
			}
			labels.put(key, label != null ? label : key);
		}
		return labels;
	}

	static Long idAfter(String key, String prefix) {
		if (key == null || !key.startsWith(prefix)) {
			return null;
		}
		try {
			return Long.valueOf(key.substring(prefix.length()));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static void collectId(String key, String prefix, Set<Long> ids) {
		Long id = idAfter(key, prefix);
		if (id != null) {
			ids.add(id);
		}
	}

	private static String lookup(String key, String prefix, Map<Long, String> titles, String labelPrefix) {
		Long id = idAfter(key, prefix);
		String title = id != null ? titles.get(id) : null;
		return title != null ? labelPrefix + title : null;
	}
}
