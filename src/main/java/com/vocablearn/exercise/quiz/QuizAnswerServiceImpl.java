package com.vocablearn.exercise.quiz;

import com.vocablearn.content.quiz.GrammarFormClassifier.FormTag;
import com.vocablearn.content.quiz.GrammarFormClassifier;
import com.vocablearn.content.quiz.QuizQuestion;
import com.vocablearn.content.quiz.QuizQuestionRepository;
import com.vocablearn.content.quiz.QuizSet;
import com.vocablearn.content.quiz.QuizSetKind;
import com.vocablearn.content.quiz.QuizSetRepository;
import com.vocablearn.content.quiz.QuizSkillTagger;
import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.exception.ResourceNotFoundException;
import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.core.learning.SkillKeys;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ItemOutcome;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class QuizAnswerServiceImpl implements QuizAnswerService {

	private static final Set<String> LETTERS = Set.of("A", "B", "C", "D", "E");
	static final int MAX_ANSWERS = 200;
	/** Home skill for modal-word concepts, so "mword:must" is not tied to simple or perfect modals. */
	static final String MODAL_WORD_SKILL = SkillKeys.GRAMMAR + ".modal";

	private final QuizSetRepository quizSetRepository;
	private final QuizQuestionRepository quizQuestionRepository;
	private final AnswerPublisher answerPublisher;

	@Override
	public QuizAnswerSubmissionResultDto submit(Long userId, Long quizSetId, QuizAnswerSubmissionDto submission) {
		QuizSet quizSet = quizSetRepository.findById(quizSetId)
				.orElseThrow(() -> new ResourceNotFoundException("Quiz set not found: " + quizSetId));
		if (submission == null || submission.answers() == null) {
			throw new BadRequestException("answers is required");
		}
		if (submission.answers().size() > MAX_ANSWERS) {
			throw new BadRequestException("At most " + MAX_ANSWERS + " answers per request");
		}
		// One answer per question: a repeated question keeps its last answer.
		Map<Long, QuizAnswerDto> byQuestion = new LinkedHashMap<>();
		for (QuizAnswerDto answer : submission.answers()) {
			if (answer == null || answer.questionId() == null) {
				throw new BadRequestException("Every answer needs a questionId");
			}
			byQuestion.remove(answer.questionId());
			byQuestion.put(answer.questionId(), answer);
		}

		List<QuizAnswerResultDto> results = new ArrayList<>();
		List<ItemOutcome> outcomes = new ArrayList<>();
		int correctCount = 0;

		for (QuizAnswerDto answer : byQuestion.values()) {
			QuizQuestion question = quizQuestionRepository.findById(answer.questionId()).orElse(null);
			if (question == null || !question.getQuizSet().getId().equals(quizSetId)) {
				throw new BadRequestException("Question " + answer.questionId() + " does not belong to quiz set " + quizSetId);
			}
			String selected = answer.selectedOption() == null ? "" : answer.selectedOption().trim().toUpperCase(Locale.ROOT);
			if (!LETTERS.contains(selected)) {
				throw new BadRequestException("selectedOption must be one of A-E");
			}

			boolean correct = selected.equalsIgnoreCase(question.getCorrectOption());
			if (correct) {
				correctCount++;
			}
			List<String> skillKeys = question.getSkillKeys() != null
					? QuizSkillTagger.parse(question.getSkillKeys())
					: QuizSkillTagger.skillKeyList(quizSet.getKind(), question);
			results.add(new QuizAnswerResultDto(question.getId(), correct, question.getCorrectOption(), skillKeys));
			outcomes.addAll(outcomesFor(quizSet.getKind(), question, selected, correct, skillKeys));
		}

		answerPublisher.publish(userId, AnswerSource.EXAM_QUIZ, null, outcomes);
		return new QuizAnswerSubmissionResultDto(results, correctCount, results.size());
	}

	/**
	 * Grammar set: one outcome per blank. On a wrong answer only the blanks
	 * whose structure differs are blamed (with the picked form as the
	 * confused concept) and the blanks the user did get right are credited;
	 * if the classifier sees no difference at all, every blank's skill is
	 * blamed without touching any form concept. Other sets: a single outcome
	 * for the question type.
	 */
	public static List<ItemOutcome> outcomesFor(
			String setKind, QuizQuestion question, String selected, boolean correct, List<String> questionSkills) {
		String itemPrefix = "quizq:" + question.getId() + "#";
		if (!QuizSetKind.GRAMMAR.name().equals(setKind)) {
			List<String> skills = questionSkills.isEmpty() ? List.of(SkillKeys.EXAM) : questionSkills;
			return List.of(new ItemOutcome(itemPrefix + 1, skills, null, correct, null, selected));
		}

		List<FormTag> expectedTags = GrammarFormClassifier.classifyOption(
				nullToEmpty(QuizSkillTagger.optionText(question, question.getCorrectOption())));
		List<FormTag> selectedTags = GrammarFormClassifier.classifyOption(
				nullToEmpty(QuizSkillTagger.optionText(question, selected)));

		List<ItemOutcome> outcomes = new ArrayList<>();
		List<ItemOutcome> creditedBlanks = new ArrayList<>();
		for (int i = 0; i < expectedTags.size(); i++) {
			FormTag expected = expectedTags.get(i);
			if (expected == null) {
				continue;
			}
			String itemRef = itemPrefix + (i + 1);
			ConceptRef expectedRef = new ConceptRef(ConceptKeys.form(expected.code()), expected.baseSkill());

			if (correct) {
				outcomes.add(new ItemOutcome(itemRef, skillsOf(expected), expectedRef, true, null, selected));
				continue;
			}

			FormTag picked = i < selectedTags.size() ? selectedTags.get(i) : null;
			if (picked == null) {
				continue;
			}
			boolean sameModalWord = expected.modalWord() == null || picked.modalWord() == null
					|| expected.modalWord().equals(picked.modalWord());
			if (expected.code().equals(picked.code()) && sameModalWord) {
				creditedBlanks.add(new ItemOutcome(itemRef, skillsOf(expected), expectedRef, true, null, selected));
				continue;
			}
			if (!expected.code().equals(picked.code())) {
				List<String> blamed = new ArrayList<>();
				if (!expected.baseSkill().equals(picked.baseSkill())) {
					blamed.add(expected.baseSkill());
				}
				if (expected.passive() != picked.passive()) {
					blamed.add(SkillKeys.PASSIVE);
				}
				if (blamed.isEmpty()) {
					blamed.add(expected.baseSkill());
				}
				ConceptRef pickedRef = new ConceptRef(ConceptKeys.form(picked.code()), picked.baseSkill());
				outcomes.add(new ItemOutcome(itemRef, blamed, expectedRef, false, pickedRef, selected));
			} else {
				ConceptRef expectedWord = new ConceptRef(ConceptKeys.modalWord(expected.modalWord()), MODAL_WORD_SKILL);
				ConceptRef pickedWord = new ConceptRef(ConceptKeys.modalWord(picked.modalWord()), MODAL_WORD_SKILL);
				outcomes.add(new ItemOutcome(
						itemRef, List.of(expected.baseSkill()), expectedWord, false, pickedWord, selected));
			}
		}

		if (!correct && outcomes.isEmpty()) {
			// The classifier sees no structural difference: blame every blank's skill, no concept, no confusion pair.
			for (int i = 0; i < expectedTags.size(); i++) {
				FormTag expected = expectedTags.get(i);
				if (expected != null) {
					outcomes.add(new ItemOutcome(
							itemPrefix + (i + 1), List.of(expected.baseSkill()), null, false, null, selected));
				}
			}
		} else if (!correct) {
			outcomes.addAll(creditedBlanks);
		}
		if (outcomes.isEmpty()) {
			outcomes.add(new ItemOutcome(itemPrefix + 1, List.of(SkillKeys.GRAMMAR), null, correct, null, selected));
		}
		return outcomes;
	}

	private static List<String> skillsOf(FormTag tag) {
		return tag.passive() ? List.of(tag.baseSkill(), SkillKeys.PASSIVE) : List.of(tag.baseSkill());
	}

	private static String nullToEmpty(String text) {
		return text == null ? "" : text;
	}
}
