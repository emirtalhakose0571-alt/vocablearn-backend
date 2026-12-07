package com.vocablearn.adaptive;

import com.vocablearn.adaptive.ContentIndex.ConceptItem;
import com.vocablearn.adaptive.ContentIndex.ExamItem;
import com.vocablearn.adaptive.ContentIndex.Snapshot;
import com.vocablearn.analysis.WeaknessQueryService.ConceptState;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Small hand-made content snapshot for unit tests. */
final class Fixtures {

	private Fixtures() {
	}

	static ConceptItem vocab(long id, long passage, String term, String meaning, String example) {
		return new ConceptItem("vocab:" + id, "vocab", id, "vocab.passage." + passage, (int) passage, (int) id, "P" + passage,
				term, meaning, example);
	}

	static ConceptItem conj(long id, long cat, String group, String term, String meaning, String example) {
		return new ConceptItem("conj:" + id, "conj", id, "conj.cat." + cat, (int) cat, (int) id, group, term, meaning, example);
	}

	static ExamItem exam(long id, String setKind, List<String> skills, Set<String> forms, Set<String> words) {
		return new ExamItem(id, setKind, skills, forms, words, "Question " + id + " ----.",
				List.of("a" + id, "b" + id, "c" + id, "d" + id, "e" + id), "C", "note", "çeviri");
	}

	static ConceptState state(String key, String skill, double weakness, int attempts, int reps, int lapses,
			double interval, Instant due) {
		String kind = key.substring(0, key.indexOf(':'));
		return new ConceptState(key, kind, skill, weakness, attempts, reps, lapses, interval, due, due);
	}

	static List<ConceptItem> vocabulary() {
		List<ConceptItem> list = new ArrayList<>();
		String[][] words = {
				{"adopt", "benimsemek", "Many people are adopting these diets for health reasons."},
				{"adapt", "uyum sağlamak", "Animals adapt to cold climates over many generations."},
				{"abandon", "terk etmek", "They had to abandon the ship before it sank."},
				{"enhance", "geliştirmek, artırmak", "Good lighting can enhance the mood of a room."},
				{"decline", "azalmak, düşüş", "Sales declined sharply after the new tax was introduced."},
				{"shortage", "kıtlık, eksiklik", "The city faced a severe water shortage last summer."},
				{"vessel", "gemi", "The vessel sailed slowly into the harbour at dawn."},
				{"tendency", "eğilim", "There is a tendency to blame others for our mistakes."},
				{"peculiar", "tuhaf, garip", "The soup had a peculiar taste that nobody liked."},
				{"boost", "artırmak", "The campaign aims to boost local tourism this year."},
		};
		for (int i = 0; i < words.length; i++) {
			list.add(vocab(i + 1, i < 5 ? 1 : 2, words[i][0], words[i][1], words[i][2]));
		}
		return list;
	}

	static List<ConceptItem> conjunctions() {
		return List.of(
				conj(101, 1, "ZITLIK", "although", "-e rağmen", "Although it rained, we went out."),
				conj(102, 1, "ZITLIK", "even though", "-se bile", "Even though he was tired, he kept working."),
				conj(103, 2, "SEBEP", "because", "çünkü", "We stayed home because it was cold."),
				conj(104, 3, "SONUÇ", "therefore", "bu nedenle", "He was ill; therefore, he missed the exam."),
				conj(105, 4, "AMAÇ", "so that", "-sın diye", "She whispered so that nobody would hear."),
				conj(106, 5, "KOŞUL", "unless", "-medikçe", "You will fail unless you study harder."),
				conj(107, 6, "EKLEME", "moreover", "dahası", "The plan is cheap; moreover, it is quick."),
				conj(108, 7, "ÖRNEK", "for instance", "örneğin", "Some birds, for instance penguins, cannot fly."));
	}

	static Snapshot snapshot(List<ConceptItem> concepts, List<ExamItem> exams, List<String> corpus) {
		Map<String, ConceptItem> byKey = new TreeMap<>();
		Map<String, List<ConceptItem>> bySkill = new TreeMap<>();
		Map<String, List<ConceptItem>> byKind = new TreeMap<>();
		for (ConceptItem c : concepts) {
			byKey.put(c.conceptKey(), c);
			bySkill.computeIfAbsent(c.skillKey(), k -> new ArrayList<>()).add(c);
			byKind.computeIfAbsent(c.kind(), k -> new ArrayList<>()).add(c);
		}
		Map<Long, ExamItem> byId = new TreeMap<>();
		Map<String, List<ExamItem>> examBySkill = new TreeMap<>();
		Map<String, List<ExamItem>> bySet = new TreeMap<>();
		Map<String, List<ExamItem>> byForm = new TreeMap<>();
		Map<String, List<ExamItem>> byWord = new TreeMap<>();
		for (ExamItem e : exams) {
			byId.put(e.id(), e);
			bySet.computeIfAbsent(e.setKind(), k -> new ArrayList<>()).add(e);
			e.skillKeys().forEach(s -> examBySkill.computeIfAbsent(s, k -> new ArrayList<>()).add(e));
			e.formCodes().forEach(f -> byForm.computeIfAbsent(f, k -> new ArrayList<>()).add(e));
			e.modalWords().forEach(w -> byWord.computeIfAbsent(w, k -> new ArrayList<>()).add(e));
		}
		return new Snapshot(byKey, bySkill, byKind, byId, examBySkill, bySet, byForm, byWord, corpus);
	}
}
