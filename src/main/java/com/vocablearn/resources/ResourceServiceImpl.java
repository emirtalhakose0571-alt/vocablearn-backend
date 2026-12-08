package com.vocablearn.resources;

import com.vocablearn.content.passage.Passage;
import com.vocablearn.content.passage.PassageParagraph;
import com.vocablearn.content.passage.PassageRepository;
import com.vocablearn.content.passage.PassageSentence;
import com.vocablearn.content.passage.VocabularyWord;
import com.vocablearn.content.quiz.QuizQuestion;
import com.vocablearn.content.quiz.QuizSet;
import com.vocablearn.content.quiz.QuizSetKind;
import com.vocablearn.content.quiz.QuizSetRepository;
import com.vocablearn.content.quiz.QuizSkillTagger;
import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.exception.ResourceNotFoundException;
import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.core.learning.ContentChangedEvent;
import com.vocablearn.core.learning.SkillKeys;
import com.vocablearn.resources.ResourceTextParser.Parsed;
import com.vocablearn.resources.ResourceTextParser.Question;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@ResourcesModule
@RequiredArgsConstructor
public class ResourceServiceImpl implements ResourceService {

	/** Yüklenen içerik seed sıralarıyla çakışmasın diye bu sıradan başlar. */
	static final int UPLOAD_ORDER_BASE = 1000;
	static final String UPLOAD_LEVEL = "PDF";

	private static final List<String> ALL_EXAMS = List.of(ExamTag.YDS.name(), ExamTag.YOKDIL.name(),
			ExamTag.YDT.name());

	private final LearningResourceRepository resourceRepository;
	private final PassageRepository passageRepository;
	private final QuizSetRepository quizSetRepository;
	private final PdfTextExtractor pdfTextExtractor;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	@PersistenceContext
	private EntityManager entityManager;

	@Override
	@Transactional(readOnly = true)
	public List<ResourceDto> list(Long userId, boolean admin) {
		List<LearningResource> uploads = resourceRepository.findAllByOrderByCreatedAtDesc();
		Set<Long> uploadPassages = new HashSet<>();
		Set<Long> uploadQuizSets = new HashSet<>();
		for (LearningResource r : uploads) {
			if (r.getPassageId() != null) {
				uploadPassages.add(r.getPassageId());
			}
			if (r.getQuizSetId() != null) {
				uploadQuizSets.add(r.getQuizSetId());
			}
		}

		List<ResourceDto> out = new ArrayList<>();
		for (LearningResource r : uploads) {
			out.add(toDto(r, admin || (userId != null && userId.equals(r.getOwnerId()))));
		}
		out.addAll(builtIns(uploadPassages, uploadQuizSets));
		return out;
	}

	private List<ResourceDto> builtIns(Set<Long> uploadPassages, Set<Long> uploadQuizSets) {
		List<ResourceDto> out = new ArrayList<>();

		Map<Long, Set<String>> examsBySet = new HashMap<>();
		for (Object[] r : rows("select distinct q.quizSet.id, q.examLabel from QuizQuestion q")) {
			ExamTag tag = ExamTag.fromExamLabel((String) r[1]);
			if (tag != null) {
				examsBySet.computeIfAbsent((Long) r[0], k -> new TreeSet<>()).add(tag.name());
			}
		}
		for (Object[] r : rows("select s.id, s.title, count(q) from QuizSet s left join s.questions q "
				+ "group by s.id, s.title, s.orderIndex order by s.orderIndex")) {
			long id = (Long) r[0];
			if (uploadQuizSets.contains(id)) {
				continue;
			}
			List<String> exams = examsBySet.containsKey(id) ? List.copyOf(examsBySet.get(id)) : ALL_EXAMS;
			out.add(new ResourceDto("builtin-quiz-" + id, true, "QUIZ_SET", (String) r[1],
					"Çıkmış soru seti", exams, 0, 0, ((Long) r[2]).intValue(), null, id, null, null, null, false,
					"/quizzes/" + id));
		}

		long passages = 0;
		long words = 0;
		for (Object[] r : rows("select p.id, (select count(w) from VocabularyWord w where w.passage = p) from Passage p")) {
			if (!uploadPassages.contains((Long) r[0])) {
				passages++;
				words += (Long) r[1];
			}
		}
		if (passages > 0) {
			out.add(new ResourceDto("builtin-passages", true, "PASSAGES", "Okuma parçaları",
					passages + " parça, bağlam içinde kelime", ALL_EXAMS, (int) words, 0, 0, null, null, null, null, null,
					false, "/passages"));
		}
		long conjunctions = count("select count(e) from ConjunctionEntry e");
		if (conjunctions > 0) {
			out.add(new ResourceDto("builtin-conjunctions", true, "CONJUNCTIONS", "Bağlaçlar",
					"Konu başlıklarına göre bağlaçlar", ALL_EXAMS, (int) conjunctions, 0, 0, null, null, null, null,
					null, false, "/conjunctions"));
		}
		long modals = count("select count(e) from ModalEntry e");
		if (modals > 0) {
			out.add(new ResourceDto("builtin-modals", true, "MODALS", "Modals", "Modal fiiller ve işlevleri",
					ALL_EXAMS, (int) modals, 0, 0, null, null, null, null, null, false, "/modals"));
		}
		return out;
	}

	@Override
	@Transactional
	public ResourceDto upload(Long userId, String fileName, byte[] bytes, String exam, String title) {
		ExamTag tag = ExamTag.parse(exam);
		if (tag == null) {
			throw new BadRequestException("Geçersiz sınav sekmesi: " + exam);
		}
		if (bytes == null || bytes.length < 5 || !new String(bytes, 0, 5, StandardCharsets.ISO_8859_1).equals("%PDF-")) {
			throw new BadRequestException("Yalnızca PDF dosyaları yüklenebilir.");
		}
		PdfTextExtractor.Result extracted = pdfTextExtractor.extract(bytes);
		if (extracted.looksScanned()) {
			throw new BadRequestException("Bu PDF'te seçilebilir metin yok (taranmış/görüntü PDF). "
					+ "Taranmış PDF'ler desteklenmiyor; metni seçilebilen bir PDF yükleyin.");
		}
		Parsed parsed = ResourceTextParser.parse(extracted.text());
		if (parsed.isEmpty()) {
			throw new BadRequestException("PDF okundu ama öğrenilebilir içerik bulunamadı. Desteklenen biçimler: "
					+ "İngilizce okuma metni, \"kelime - anlam\" listesi veya A)–E) şıklı soru kitapçığı (cevap anahtarıyla).");
		}

		String resolvedTitle = resolveTitle(title, fileName);
		LearningResource resource = new LearningResource();
		resource.setOwnerId(userId);
		resource.setTitle(resolvedTitle);
		resource.setExam(tag.name());
		resource.setFileName(fileName == null ? null : truncate(fileName, 255));
		resource.setCreatedAt(clock.instant());
		resource.setWordCount(parsed.words().size());
		resource.setSentenceCount(parsed.sentenceCount());
		resource.setQuestionCount(parsed.questions().size());

		if (!parsed.words().isEmpty() || !parsed.paragraphs().isEmpty()) {
			resource.setPassageId(passageRepository.save(toPassage(resolvedTitle, parsed)).getId());
		}
		if (!parsed.questions().isEmpty()) {
			resource.setQuizSetId(quizSetRepository.save(toQuizSet(resolvedTitle, tag, parsed.questions())).getId());
		}
		resource.setNotes(notes(parsed, extracted));
		LearningResource saved = resourceRepository.save(resource);
		events.publishEvent(ContentChangedEvent.added());
		return toDto(saved, true);
	}

	@Override
	@Transactional
	public void delete(Long userId, boolean admin, long resourceId) {
		LearningResource resource = resourceRepository.findById(resourceId)
				.orElseThrow(() -> new ResourceNotFoundException("Kaynak bulunamadı"));
		if (!admin && (userId == null || !userId.equals(resource.getOwnerId()))) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bu kaynağı yalnızca ekleyen kişi silebilir");
		}
		Set<String> removedConcepts = new LinkedHashSet<>();
		Set<String> removedSkills = new LinkedHashSet<>();
		resourceRepository.delete(resource);
		resourceRepository.flush();
		if (resource.getPassageId() != null) {
			Long passageId = resource.getPassageId();
			for (Object id : entityManager
					.createQuery("select w.id from VocabularyWord w where w.passage.id = :p")
					.setParameter("p", passageId).getResultList()) {
				removedConcepts.add(ConceptKeys.vocab((Long) id));
			}
			removedSkills.add(SkillKeys.vocabPassage(passageId));
			passageRepository.findById(passageId).ifPresent(passageRepository::delete);
		}
		if (resource.getQuizSetId() != null) {
			quizSetRepository.findById(resource.getQuizSetId()).ifPresent(quizSetRepository::delete);
		}
		events.publishEvent(new ContentChangedEvent(Set.copyOf(removedConcepts), Set.copyOf(removedSkills)));
	}

	// ---- building content ----------------------------------------------------------------

	private Passage toPassage(String title, Parsed parsed) {
		Passage passage = new Passage();
		passage.setTitle(truncate(title, 255));
		passage.setLevel(UPLOAD_LEVEL);
		passage.setOrderIndex(nextOrder("select max(p.orderIndex) from Passage p"));
		int pIndex = 0;
		for (List<String> sentences : parsed.paragraphs()) {
			PassageParagraph paragraph = new PassageParagraph();
			paragraph.setPassage(passage);
			paragraph.setOrderIndex(pIndex++);
			int sIndex = 0;
			for (String text : sentences) {
				PassageSentence sentence = new PassageSentence();
				sentence.setParagraph(paragraph);
				sentence.setOrderIndex(sIndex++);
				sentence.setEnglishText(text);
				sentence.setTurkishText("");
				paragraph.getSentences().add(sentence);
			}
			passage.getParagraphs().add(paragraph);
		}
		int wIndex = 0;
		for (ResourceTextParser.Word w : parsed.words()) {
			VocabularyWord word = new VocabularyWord();
			word.setPassage(passage);
			word.setOrderIndex(wIndex++);
			word.setEnglishTerm(truncate(w.term(), 255));
			word.setTurkishMeaning(truncate(w.meaning(), 255));
			word.setExampleSentence(w.example());
			passage.getVocabulary().add(word);
		}
		return passage;
	}

	private QuizSet toQuizSet(String title, ExamTag tag, List<Question> questions) {
		QuizSet set = new QuizSet();
		set.setTitle(truncate(title, 255));
		set.setDescription("PDF'ten çıkarılan " + questions.size() + " soru (" + tag.label() + ")");
		set.setOrderIndex(nextOrder("select max(s.orderIndex) from QuizSet s"));
		set.setKind(guessKind(questions).name());
		int order = 1;
		for (Question q : questions) {
			QuizQuestion question = new QuizQuestion();
			question.setQuizSet(set);
			question.setOrderIndex(order++);
			question.setExamLabel(tag.label());
			question.setPromptText(q.prompt());
			question.setOptionA(q.options().get(0));
			question.setOptionB(q.options().get(1));
			question.setOptionC(q.options().get(2));
			question.setOptionD(q.options().get(3));
			question.setOptionE(q.options().get(4));
			question.setCorrectOption(q.correct());
			question.setSkillKeys(QuizSkillTagger.skillKeysFor(set.getKind(), question));
			set.getQuestions().add(question);
		}
		return set;
	}

	/**
	 * Boşluklu ("----") ve kısa şıklı sorular dilbilgisi/kelime, boşluklu ve
	 * uzun şıklılar cümle tamamlama, boşluksuzlar anlam (restatement) kabul edilir.
	 */
	static QuizSetKind guessKind(List<Question> questions) {
		int blanks = 0;
		int shortOptions = 0;
		for (Question q : questions) {
			if (q.prompt().contains("----")) {
				blanks++;
			}
			double avgWords = q.options().stream().mapToInt(o -> o.split("\\s+").length).average().orElse(0);
			if (avgWords <= 4) {
				shortOptions++;
			}
		}
		if (blanks * 2 < questions.size()) {
			return QuizSetKind.RESTATEMENT;
		}
		return shortOptions * 2 >= questions.size() ? QuizSetKind.GRAMMAR : QuizSetKind.SENTENCE_COMPLETION;
	}

	private static String notes(Parsed parsed, PdfTextExtractor.Result extracted) {
		List<String> notes = new ArrayList<>();
		if (parsed.unansweredQuestions() > 0) {
			notes.add(parsed.unansweredQuestions() + " sorunun cevabı bulunamadığı için alınmadı "
					+ "(PDF'te \"Cevap anahtarı\" bölümü veya \"Cevap: C\" satırı olmalı).");
		}
		if (parsed.words().isEmpty() && !parsed.paragraphs().isEmpty()) {
			notes.add("Kelime listesi bulunamadı; metin cümleleri boşluk doldurma alıştırmalarında kullanılacak.");
		}
		if (parsed.truncated()) {
			notes.add("Dosya çok uzun olduğu için içeriğin bir kısmı alındı.");
		}
		if (extracted.pages() > PdfTextExtractor.MAX_PAGES) {
			notes.add("Yalnızca ilk " + PdfTextExtractor.MAX_PAGES + " sayfa işlendi.");
		}
		return notes.isEmpty() ? null : String.join(" ", notes);
	}

	// ---- helpers -------------------------------------------------------------------------

	private ResourceDto toDto(LearningResource r, boolean deletable) {
		ExamTag tag = ExamTag.parse(r.getExam());
		String link = r.getQuizSetId() != null ? "/quizzes/" + r.getQuizSetId()
				: r.getPassageId() != null ? "/passages/" + r.getPassageId() : null;
		return new ResourceDto("upload-" + r.getId(), false, "UPLOAD", r.getTitle(),
				tag != null ? tag.label() + " · PDF" : "PDF", List.of(r.getExam()), r.getWordCount(),
				r.getSentenceCount(), r.getQuestionCount(), r.getPassageId(), r.getQuizSetId(), r.getFileName(),
				r.getCreatedAt() == null ? null : r.getCreatedAt().toString(), r.getNotes(), deletable, link);
	}

	static String resolveTitle(String title, String fileName) {
		if (title != null && !title.isBlank()) {
			return truncate(title.strip(), 200);
		}
		if (fileName != null && !fileName.isBlank()) {
			String base = fileName.replaceAll("^.*[\\\\/]", "").replaceAll("(?i)\\.pdf$", "").replace('_', ' ').strip();
			if (!base.isEmpty()) {
				return truncate(base, 200);
			}
		}
		return "Harici kaynak";
	}

	private int nextOrder(String jpql) {
		Integer max = entityManager.createQuery(jpql, Integer.class).getSingleResult();
		return Math.max(UPLOAD_ORDER_BASE, (max == null ? 0 : max) + 1);
	}

	private long count(String jpql) {
		return entityManager.createQuery(jpql, Long.class).getSingleResult();
	}

	@SuppressWarnings("unchecked")
	private List<Object[]> rows(String jpql) {
		return entityManager.createQuery(jpql).getResultList();
	}

	private static String truncate(String s, int max) {
		return s.length() <= max ? s : s.substring(0, max);
	}
}
