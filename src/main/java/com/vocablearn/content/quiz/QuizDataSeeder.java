package com.vocablearn.content.quiz;

import com.vocablearn.content.modal.ModalDataSeeder;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Loads the ETL-generated quizzes-seed.json (exam-question "QUIZ" module)
 * into the database on startup. Idempotent per-set rather than all-or-
 * nothing: a set already present (matched by title) is left untouched, but
 * any new set added to the JSON later (e.g. a newly-ETL'd exam-question
 * type) still gets inserted on the next startup. Mirrors {@link
 * ConjunctionDataSeeder}/{@link ModalDataSeeder} in spirit, just for the
 * quizzes domain.
 */
@Component
@RequiredArgsConstructor
@Slf4j
@Order(4)
public class QuizDataSeeder implements CommandLineRunner {

	private static final String SEED_RESOURCE = "data/quizzes-seed.json";

	private final QuizSetRepository quizSetRepository;
	private final ObjectMapper objectMapper;

	@Override
	@Transactional
	public void run(String... args) throws Exception {
		List<SeedQuizSet> seedQuizSets;
		try (InputStream in = new ClassPathResource(SEED_RESOURCE).getInputStream()) {
			seedQuizSets = objectMapper.readValue(in, new tools.jackson.core.type.TypeReference<List<SeedQuizSet>>() {
			});
		}

		List<String> existingTitles = quizSetRepository.findAll().stream().map(QuizSet::getTitle).toList();

		int inserted = 0;
		for (SeedQuizSet seed : seedQuizSets) {
			if (existingTitles.contains(seed.title())) {
				continue;
			}
			quizSetRepository.save(toEntity(seed));
			inserted++;
		}
		log.info("Seeded {} new quiz set(s) from {} ({} already present)", inserted, SEED_RESOURCE,
				seedQuizSets.size() - inserted);

		backfillTags(seedQuizSets);
	}

	/**
	 * Databases seeded before skill tagging existed have sets without a kind;
	 * fill those in. Question skill keys are recomputed on every start and
	 * saved only where they changed, so stored tags always match the current
	 * rule-based tagger.
	 */
	private void backfillTags(List<SeedQuizSet> seedQuizSets) {
		Map<String, String> kindByTitle = new HashMap<>();
		for (SeedQuizSet seed : seedQuizSets) {
			if (seed.kind() != null) {
				kindByTitle.put(seed.title(), seed.kind());
			}
		}
		int updated = 0;
		for (QuizSet quizSet : quizSetRepository.findAll()) {
			boolean changed = false;
			if (quizSet.getKind() == null && kindByTitle.containsKey(quizSet.getTitle())) {
				quizSet.setKind(kindByTitle.get(quizSet.getTitle()));
				changed = true;
			}
			for (QuizQuestion question : quizSet.getQuestions()) {
				// Recomputed every start: tags follow tagger/classifier fixes instead of going stale.
				String tags = QuizSkillTagger.skillKeysFor(quizSet.getKind(), question);
				if (tags != null && !tags.equals(question.getSkillKeys())) {
					question.setSkillKeys(tags);
					changed = true;
				}
			}
			if (changed) {
				quizSetRepository.save(quizSet);
				updated++;
			}
		}
		if (updated > 0) {
			log.info("Back-filled skill tags for {} quiz set(s)", updated);
		}
	}

	private QuizSet toEntity(SeedQuizSet seed) {
		QuizSet quizSet = new QuizSet();
		quizSet.setTitle(seed.title());
		quizSet.setDescription(seed.description());
		quizSet.setOrderIndex(seed.order());
		quizSet.setKind(seed.kind());

		for (SeedQuizQuestion seedQuestion : seed.questions()) {
			QuizQuestion question = new QuizQuestion();
			question.setQuizSet(quizSet);
			question.setOrderIndex(seedQuestion.order());
			question.setExamLabel(seedQuestion.examLabel());
			question.setPromptText(seedQuestion.promptText());
			question.setTurkishTranslation(seedQuestion.turkishTranslation());
			question.setOptionA(seedQuestion.optionA());
			question.setOptionB(seedQuestion.optionB());
			question.setOptionC(seedQuestion.optionC());
			question.setOptionD(seedQuestion.optionD());
			question.setOptionE(seedQuestion.optionE());
			question.setCorrectOption(seedQuestion.correctOption());
			question.setExplanation(seedQuestion.explanation());
			question.setSkillKeys(QuizSkillTagger.skillKeysFor(seed.kind(), question));
			quizSet.getQuestions().add(question);
		}

		return quizSet;
	}
}
