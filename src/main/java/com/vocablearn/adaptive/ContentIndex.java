package com.vocablearn.adaptive;

import com.vocablearn.content.passage.ComprehensionQuestion;
import com.vocablearn.content.quiz.GrammarFormClassifier.FormTag;
import com.vocablearn.content.quiz.GrammarFormClassifier;
import com.vocablearn.content.quiz.QuizSkillTagger;
import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.core.learning.ContentChangedEvent;
import com.vocablearn.core.learning.SkillKeys;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Immutable in-memory snapshot of everything the planner and template engine
 * need (≈1.2k concepts, 1.2k past-exam questions, a few hundred corpus
 * sentences). Plain records only, so no lazy loading after the snapshot.
 * Built on first use; {@link #reload()} rebuilds it (tests, content changes).
 */
@Component
@AdaptiveModule
public class ContentIndex {

	/** One quizzable concept: a vocabulary word, a conjunction or a modal. */
	public record ConceptItem(String conceptKey, String kind, long id, String skillKey, int groupOrder, int order,
			String group, String term, String meaning, String example) {
	}

	/** One past-exam question, with what the grammar classifier sees in its correct option. */
	public record ExamItem(long id, String setKind, List<String> skillKeys, Set<String> formCodes, Set<String> modalWords,
			String prompt, List<String> options, String correctOption, String explanation, String translation) {
	}

	/** One reading-comprehension question, with the text of its passage. */
	public record ReadingItem(long id, long passageId, String passageTitle, String skillKey, String question,
			List<String> options, int correctIndex, String passageText) {

		/** Same item ref the passage page's question submit logs ({@code cq:<id>}). */
		public String itemRef() {
			return "cq:" + id;
		}
	}

	public record Snapshot(
			Map<String, ConceptItem> byConceptKey,
			Map<String, List<ConceptItem>> conceptsBySkill,
			Map<String, List<ConceptItem>> byKind,
			Map<Long, ExamItem> examById,
			Map<String, List<ExamItem>> examBySkill,
			Map<String, List<ExamItem>> examBySetKind,
			Map<String, List<ExamItem>> examByForm,
			Map<String, List<ExamItem>> examByModalWord,
			List<String> corpus,
			Map<Long, ReadingItem> readingById,
			Map<String, List<ReadingItem>> readingBySkill) {

		/** Without reading questions (tests, older callers). */
		public Snapshot(Map<String, ConceptItem> byConceptKey, Map<String, List<ConceptItem>> conceptsBySkill,
				Map<String, List<ConceptItem>> byKind, Map<Long, ExamItem> examById,
				Map<String, List<ExamItem>> examBySkill, Map<String, List<ExamItem>> examBySetKind,
				Map<String, List<ExamItem>> examByForm, Map<String, List<ExamItem>> examByModalWord, List<String> corpus) {
			this(byConceptKey, conceptsBySkill, byKind, examById, examBySkill, examBySetKind, examByForm, examByModalWord,
					corpus, Map.of(), Map.of());
		}

		public List<ConceptItem> ofKind(String kind) {
			return byKind.getOrDefault(kind, List.of());
		}

		public Set<String> supportedSkills() {
			Set<String> s = new LinkedHashSet<>(conceptsBySkill.keySet());
			s.addAll(examBySkill.keySet());
			s.addAll(readingBySkill.keySet());
			return s;
		}

		/** Distinct group names of a kind (conj groups / modal functions), sorted. */
		public List<String> groups(String kind) {
			return ofKind(kind).stream().map(ConceptItem::group).filter(g -> g != null && !g.isBlank()).distinct()
					.sorted().toList();
		}
	}

	private static final Pattern NON_ENGLISH = Pattern.compile("[çğıöşüÇĞİÖŞÜ]");

	@PersistenceContext
	private EntityManager entityManager;

	private final TransactionTemplate readOnly;
	private volatile Snapshot snapshot;

	public ContentIndex(PlatformTransactionManager transactionManager) {
		this.readOnly = new TransactionTemplate(transactionManager);
		this.readOnly.setReadOnly(true);
	}

	public Snapshot get() {
		Snapshot s = snapshot;
		if (s == null) {
			synchronized (this) {
				if (snapshot == null) {
					snapshot = readOnly.execute(status -> build());
				}
				s = snapshot;
			}
		}
		return s;
	}

	public synchronized void reload() {
		snapshot = null;
	}

	/** Kaynak eklendi/silindi: bir sonraki istekte dizin yeniden kurulur (commit sonrası). */
	@TransactionalEventListener(fallbackExecution = true)
	public void onContentChanged(ContentChangedEvent event) {
		reload();
	}

	/** Category title up to the first "(" — the broader group the quizzes ask about. */
	static String groupOf(String title) {
		if (title == null) {
			return "";
		}
		int paren = title.indexOf('(');
		return (paren >= 0 ? title.substring(0, paren) : title).trim();
	}

	private Snapshot build() {
		List<ConceptItem> concepts = new ArrayList<>();
		for (Object[] r : rows("select w.id, p.id, p.orderIndex, w.orderIndex, p.title, w.englishTerm, w.turkishMeaning, "
				+ "w.exampleSentence from VocabularyWord w join w.passage p")) {
			long id = (Long) r[0];
			concepts.add(new ConceptItem(ConceptKeys.vocab(id), ConceptKeys.VOCAB, id, SkillKeys.vocabPassage((Long) r[1]),
					(Integer) r[2], (Integer) r[3], (String) r[4], (String) r[5], (String) r[6], (String) r[7]));
		}
		for (Object[] r : rows("select e.id, c.id, c.orderIndex, e.orderIndex, c.title, e.englishTerm, e.turkishMeaning, "
				+ "e.exampleSentence from ConjunctionEntry e join e.category c")) {
			long id = (Long) r[0];
			concepts.add(new ConceptItem(ConceptKeys.conjunction(id), ConceptKeys.CONJUNCTION, id,
					SkillKeys.conjunctionCategory((Long) r[1]), (Integer) r[2], (Integer) r[3], groupOf((String) r[4]),
					(String) r[5], (String) r[6], (String) r[7]));
		}
		for (Object[] r : rows("select e.id, c.id, c.orderIndex, e.orderIndex, c.title, e.englishTerm, e.turkishMeaning, "
				+ "e.exampleSentence from ModalEntry e join e.category c")) {
			long id = (Long) r[0];
			concepts.add(new ConceptItem(ConceptKeys.modal(id), ConceptKeys.MODAL, id, SkillKeys.modalCategory((Long) r[1]),
					(Integer) r[2], (Integer) r[3], groupOf((String) r[4]), (String) r[5], (String) r[6], (String) r[7]));
		}
		concepts.sort(Comparator.comparing(ConceptItem::kind).thenComparingInt(ConceptItem::groupOrder)
				.thenComparingInt(ConceptItem::order).thenComparingLong(ConceptItem::id));

		Map<String, ConceptItem> byKey = new TreeMap<>();
		Map<String, List<ConceptItem>> bySkill = new TreeMap<>();
		Map<String, List<ConceptItem>> byKind = new TreeMap<>();
		for (ConceptItem c : concepts) {
			byKey.put(c.conceptKey(), c);
			bySkill.computeIfAbsent(c.skillKey(), k -> new ArrayList<>()).add(c);
			byKind.computeIfAbsent(c.kind(), k -> new ArrayList<>()).add(c);
		}

		Map<Long, ExamItem> examById = new TreeMap<>();
		Map<String, List<ExamItem>> examBySkill = new TreeMap<>();
		Map<String, List<ExamItem>> examBySet = new TreeMap<>();
		Map<String, List<ExamItem>> examByForm = new TreeMap<>();
		Map<String, List<ExamItem>> examByWord = new TreeMap<>();
		List<String> corpus = new ArrayList<>();
		for (Object[] r : rows("select q.id, s.kind, q.skillKeys, q.promptText, q.optionA, q.optionB, q.optionC, q.optionD, "
				+ "q.optionE, q.correctOption, q.explanation, q.turkishTranslation from QuizQuestion q join q.quizSet s "
				+ "order by q.id")) {
			String setKind = (String) r[1];
			if (setKind == null) {
				continue;
			}
			List<String> options = new ArrayList<>();
			for (int i = 4; i <= 8; i++) {
				options.add(r[i] == null ? "" : (String) r[i]);
			}
			String correct = (String) r[9];
			Set<String> forms = new LinkedHashSet<>();
			Set<String> words = new LinkedHashSet<>();
			if ("GRAMMAR".equals(setKind) && correct != null && correct.length() == 1) {
				String correctText = options.get(correct.charAt(0) - 'A');
				for (FormTag tag : GrammarFormClassifier.classifyOption(correctText)) {
					if (tag != null) {
						forms.add(tag.code());
						if (tag.modalWord() != null) {
							words.add(tag.modalWord());
						}
					}
				}
			}
			String prompt = (String) r[3];
			ExamItem item = new ExamItem((Long) r[0], setKind, QuizSkillTagger.parse((String) r[2]), forms, words, prompt,
					options, correct, (String) r[10], (String) r[11]);
			examById.put(item.id(), item);
			examBySet.computeIfAbsent(setKind, k -> new ArrayList<>()).add(item);
			for (String skill : item.skillKeys()) {
				examBySkill.computeIfAbsent(skill, k -> new ArrayList<>()).add(item);
			}
			forms.forEach(f -> examByForm.computeIfAbsent(f, k -> new ArrayList<>()).add(item));
			words.forEach(w -> examByWord.computeIfAbsent(w, k -> new ArrayList<>()).add(item));
			if (("TRANSLATION".equals(setKind) || "RESTATEMENT".equals(setKind)) && prompt != null) {
				addCorpus(corpus, prompt);
			}
		}
		for (Object[] r : rows("select s.id, s.englishText from PassageSentence s order by s.id")) {
			addCorpus(corpus, (String) r[1]);
		}

		Map<Long, ReadingItem> readingById = new TreeMap<>();
		Map<String, List<ReadingItem>> readingBySkill = new TreeMap<>();
		loadReading(readingById, readingBySkill);

		return new Snapshot(Collections.unmodifiableMap(byKey), freeze(bySkill), freeze(byKind),
				Collections.unmodifiableMap(examById), freeze(examBySkill), freeze(examBySet), freeze(examByForm),
				freeze(examByWord), List.copyOf(corpus), Collections.unmodifiableMap(readingById), freeze(readingBySkill));
	}

	/** Comprehension questions with 2+ options, each carrying its passage's text (paragraphs separated by a blank line). */
	private void loadReading(Map<Long, ReadingItem> byId, Map<String, List<ReadingItem>> bySkill) {
		Map<Long, StringBuilder> texts = new HashMap<>();
		Map<Long, String> titles = new HashMap<>();
		long lastParagraph = -1;
		for (Object[] r : rows("select p.id, p.title, para.id, s.englishText from PassageSentence s join s.paragraph para "
				+ "join para.passage p order by p.id, para.orderIndex, para.id, s.orderIndex, s.id")) {
			long passageId = (Long) r[0];
			long paragraphId = (Long) r[2];
			titles.put(passageId, (String) r[1]);
			StringBuilder text = texts.computeIfAbsent(passageId, k -> new StringBuilder());
			if (text.length() > 0) {
				text.append(paragraphId != lastParagraph ? "\n\n" : " ");
			}
			text.append(((String) r[3]).trim());
			lastParagraph = paragraphId;
		}
		List<ComprehensionQuestion> questions = entityManager.createQuery(
				"select distinct q from ComprehensionQuestion q join fetch q.passage left join fetch q.options order by q.id",
				ComprehensionQuestion.class).getResultList();
		for (ComprehensionQuestion q : questions) {
			long passageId = q.getPassage().getId();
			List<String> options = List.copyOf(q.getOptions());
			StringBuilder text = texts.get(passageId);
			if (options.size() < 2 || q.getCorrectOptionIndex() < 0 || q.getCorrectOptionIndex() >= options.size()
					|| text == null || q.getQuestionText() == null) {
				continue;
			}
			String skill = q.getQuestionType() != null ? SkillKeys.reading(q.getQuestionType().name()) : SkillKeys.READING;
			ReadingItem item = new ReadingItem(q.getId(), passageId, titles.get(passageId), skill, q.getQuestionText(),
					options, q.getCorrectOptionIndex(), text.toString());
			byId.put(item.id(), item);
			bySkill.computeIfAbsent(skill, k -> new ArrayList<>()).add(item);
		}
	}

	private static void addCorpus(List<String> corpus, String sentence) {
		String s = sentence.trim();
		if (s.length() >= 40 && s.length() <= 260 && !s.contains("----") && !NON_ENGLISH.matcher(s).find()) {
			corpus.add(s);
		}
	}

	private static <T> Map<String, List<T>> freeze(Map<String, List<T>> map) {
		Map<String, List<T>> out = new TreeMap<>();
		map.forEach((k, v) -> out.put(k, List.copyOf(v)));
		return Collections.unmodifiableMap(out);
	}

	@SuppressWarnings("unchecked")
	private List<Object[]> rows(String jpql) {
		return entityManager.createQuery(jpql).getResultList();
	}
}
