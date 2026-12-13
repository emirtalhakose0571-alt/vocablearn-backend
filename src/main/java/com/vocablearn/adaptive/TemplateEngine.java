package com.vocablearn.adaptive;

import com.vocablearn.adaptive.BlankMaker.Cloze;
import com.vocablearn.adaptive.ContentIndex.ConceptItem;
import com.vocablearn.adaptive.ContentIndex.ExamItem;
import com.vocablearn.adaptive.ContentIndex.ReadingItem;
import com.vocablearn.adaptive.ContentIndex.Snapshot;
import com.vocablearn.adaptive.DistractorSelector.Candidate;
import com.vocablearn.adaptive.DistractorSelector.Side;
import com.vocablearn.exercise.session.IssuedItem;
import com.vocablearn.exercise.session.IssuedOption;
import com.vocablearn.exercise.session.IssuedPair;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;

/**
 * Builds items at request time from content rows plus the user's confusion
 * data: prompt, blank position, options and their order are all generated
 * (design §4). Difficulty follows the SRS stage: recognise (term → meaning),
 * recall/classify (meaning → term, term → group), use in context (cloze).
 */
@Slf4j
public final class TemplateEngine {

	static final String MC_INSTRUCTION = "Doğru seçeneği işaretleyin.";
	static final String CLOZE_INSTRUCTION = "Boşluğa uygun seçeneği işaretleyin.";
	static final String CLOZE_BASE_FORM = " (Seçenekler kelimenin yalın halidir.)";
	static final String MATCH_INSTRUCTION = "Soldaki ifadeleri sağdaki karşılıklarıyla eşleştirin.";
	static final String READING_INSTRUCTION = "Parçayı okuyun ve soruyu cevaplayın.";
	static final String EXAM_INSTRUCTION = "Çıkmış soru — doğru seçeneği işaretleyin.";

	private static final String[] LETTERS = {"A", "B", "C", "D", "E"};

	private TemplateEngine() {
	}

	/** Ladder for a concept: preferred template first, then the fallbacks in order. */
	static List<Template> ladder(String kind, int reps, Random rng) {
		int stage = Math.min(reps, 2);
		if (stage < 2 && rng.nextDouble() < AdaptiveParams.STAGE_BUMP_PROBABILITY) {
			stage++;
		}
		List<Template> byStage = switch (kind) {
			case "vocab" -> List.of(Template.VOCAB_MC_MEANING, Template.VOCAB_MC_TERM, Template.VOCAB_CLOZE);
			case "conj" -> List.of(Template.CONJ_MC_MEANING, Template.CONJ_MC_GROUP, Template.CONJ_CLOZE);
			case "modal" -> List.of(Template.MODAL_MC_MEANING, Template.MODAL_MC_FUNCTION, Template.MODAL_CLOZE);
			default -> List.of();
		};
		Set<Template> order = new LinkedHashSet<>();
		for (int s = stage; s >= 0 && !byStage.isEmpty(); s--) {
			order.add(byStage.get(s));
		}
		order.addAll(byStage);
		if ("vocab".equals(kind)) {
			order.add(Template.VOCAB_MC_TERM);
		} else if ("conj".equals(kind)) {
			order.add(Template.CONJ_MC_TERM);
		}
		return List.copyOf(order);
	}

	/** Renders a concept unit with the first template of its ladder that produces a valid item. */
	public static Optional<IssuedItem> renderConcept(PlannedUnit unit, Snapshot index, UserContext user, String itemId,
			Random rng) {
		ConceptItem c = index.byConceptKey().get(unit.conceptKey());
		if (c == null) {
			return Optional.empty();
		}
		for (Template t : ladder(c.kind(), unit.reps(), rng)) {
			Optional<IssuedItem> item = render(t, c, unit, index, user, itemId, rng);
			if (item.isPresent()) {
				return item;
			}
		}
		return Optional.empty();
	}

	/** True when at least one template works for this concept (used by the planner to skip dead content). */
	public static boolean renderable(ConceptItem c, Snapshot index) {
		Random rng = new Random(c.id());
		PlannedUnit probe = PlannedUnit.concept(PlannedUnit.Reason.NEW, c.conceptKey(), c.skillKey(), 0, 0);
		for (Template t : ladder(c.kind(), 0, rng)) {
			if (render(t, c, probe, index, UserContext.empty(), "probe", rng).isPresent()) {
				return true;
			}
		}
		return false;
	}

	static Optional<IssuedItem> render(Template t, ConceptItem c, PlannedUnit unit, Snapshot index, UserContext user,
			String itemId, Random rng) {
		return switch (t) {
			case VOCAB_MC_MEANING, CONJ_MC_MEANING, MODAL_MC_MEANING -> blank(c.meaning())
					? Optional.empty()
					: choice(t, c, unit, index, user, itemId, rng, "MULTIPLE_CHOICE", displayTerm(c), null, Side.MEANING,
							null, MC_INSTRUCTION);
			case VOCAB_MC_TERM, CONJ_MC_TERM -> blank(c.meaning())
					? Optional.empty()
					: choice(t, c, unit, index, user, itemId, rng, "MULTIPLE_CHOICE",
							"“" + c.meaning().trim() + "” " + ("vocab".equals(c.kind())
									? "anlamına gelen kelime hangisidir?"
									: "anlamını veren bağlaç hangisidir?"),
							null, Side.TERM, null, MC_INSTRUCTION);
			case CONJ_MC_GROUP, MODAL_MC_FUNCTION -> index.groups(c.kind()).size() < AdaptiveParams.OPTION_COUNT
					? Optional.empty()
					: choice(t, c, unit, index, user, itemId, rng, "MULTIPLE_CHOICE",
							"“" + displayTerm(c) + "” " + ("conj".equals(c.kind())
									? "hangi bağlaç grubuna aittir?"
									: "hangi işlevi ifade eder?"),
							null, Side.GROUP, null, MC_INSTRUCTION);
			case VOCAB_CLOZE, CONJ_CLOZE -> cloze(t, c, unit, index, user, itemId, rng);
			case MODAL_CLOZE -> modalCloze(c, unit, index, user, itemId, rng);
			default -> Optional.empty();
		};
	}

	private static Optional<IssuedItem> cloze(Template t, ConceptItem c, PlannedUnit unit, Snapshot index, UserContext user,
			String itemId, Random rng) {
		List<String> sentences = new ArrayList<>();
		if (!blank(c.example())) {
			sentences.add(c.example());
		}
		if (t == Template.VOCAB_CLOZE) {
			List<String> parts = BlankMaker.parts(c.term());
			if (!parts.isEmpty()) {
				String first = parts.get(0).toLowerCase(Locale.ROOT).split("\\s+")[0];
				String stem = first.length() > 4 ? first.substring(0, first.length() - 1) : first;
				for (String s : index.corpus()) {
					if (s.toLowerCase(Locale.ROOT).contains(stem)) {
						sentences.add(s);
					}
				}
			}
		}
		for (String sentence : WeightedSampler.shuffled(sentences, rng)) {
			Optional<Cloze> cl = BlankMaker.blank(sentence, c.term());
			if (cl.isEmpty()) {
				continue;
			}
			String instruction = CLOZE_INSTRUCTION + (cl.get().inflected() ? CLOZE_BASE_FORM : "");
			Optional<IssuedItem> item = choice(t, c, unit, index, user, itemId, rng, "FILL_BLANK", cl.get().text(), null,
					Side.TERM, cl.get().surface(), instruction);
			if (item.isPresent()) {
				item.get().setExplanationExample(sentence);
				return item;
			}
		}
		return Optional.empty();
	}

	private static Optional<IssuedItem> modalCloze(ConceptItem c, PlannedUnit unit, Snapshot index, UserContext user,
			String itemId, Random rng) {
		Optional<Cloze> cl = ModalPattern.blank(c.example(), c.term());
		if (cl.isEmpty()) {
			return Optional.empty();
		}
		String hint = blank(c.meaning()) ? null : "İpucu: " + c.meaning().trim();
		return choice(Template.MODAL_CLOZE, c, unit, index, user, itemId, rng, "FILL_BLANK", cl.get().text(), hint,
				Side.MODAL_HEAD, cl.get().surface(), CLOZE_INSTRUCTION);
	}

	private static Optional<IssuedItem> choice(Template t, ConceptItem c, PlannedUnit unit, Snapshot index,
			UserContext user, String itemId, Random rng, String type, String prompt, String hint, Side side, String surface,
			String instruction) {
		String answerText = DistractorSelector.textOf(c, side);
		if (blank(answerText)) {
			return Optional.empty();
		}
		int need = AdaptiveParams.OPTION_COUNT - 1;
		List<Candidate> distractors = DistractorSelector.pick(index, user, c, side, need, surface, rng);
		if (distractors.size() < need) {
			return Optional.empty();
		}
		List<IssuedOption> options = new ArrayList<>();
		IssuedOption answer = new IssuedOption(null, answerText, side == Side.GROUP ? null : c.conceptKey(),
				side == Side.GROUP ? null : c.skillKey(), "answer", side == Side.GROUP ? null : c.meaning());
		options.add(answer);
		for (Candidate d : distractors) {
			options.add(new IssuedOption(null, d.text(), d.conceptKey(), d.skillKey(), d.tier().name(), d.meaning()));
		}
		options = WeightedSampler.shuffled(options, rng);
		for (int i = 0; i < options.size(); i++) {
			options.get(i).setOptionId("o" + (i + 1));
		}

		IssuedItem item = base(itemId, type, t, unit, c);
		item.setInstruction(instruction);
		item.setPrompt(prompt);
		item.setHint(hint);
		item.setOptions(options);
		item.setCorrectOptionId(answer.getOptionId());
		List<String> problems = TemplateValidator.validate(item, surface);
		if (!problems.isEmpty()) {
			log.debug("Template {} for {} rejected: {}", t, c.conceptKey(), problems);
			return Optional.empty();
		}
		return Optional.of(item);
	}

	private static IssuedItem base(String itemId, String type, Template t, PlannedUnit unit, ConceptItem c) {
		IssuedItem item = new IssuedItem();
		item.setItemId(itemId);
		item.setType(type);
		item.setTemplate(t.name());
		item.setReason(unit.reason().name());
		item.setConceptKey(c.conceptKey());
		item.setSkillKey(c.skillKey());
		item.setExplanationTerm(displayTerm(c));
		item.setExplanationMeaning(c.meaning());
		item.setExplanationExample(c.example());
		return item;
	}

	public static IssuedItem renderExam(PlannedUnit unit, ExamItem q, String itemId) {
		IssuedItem item = new IssuedItem();
		item.setItemId(itemId);
		item.setType("EXAM");
		item.setTemplate(Template.EXAM_QUESTION.name());
		item.setReason(unit.reason().name());
		item.setQuizQuestionId(q.id());
		item.setSkillKey(unit.skillKey() != null ? unit.skillKey() : (q.skillKeys().isEmpty() ? null : q.skillKeys().get(0)));
		item.setInstruction(EXAM_INSTRUCTION);
		item.setPrompt(q.prompt());
		for (int i = 0; i < LETTERS.length; i++) {
			item.getOptions().add(new IssuedOption(LETTERS[i], q.options().get(i), null, null));
		}
		item.setCorrectOptionId(q.correctOption());
		int correct = q.correctOption() == null ? -1 : "ABCDE".indexOf(q.correctOption());
		item.setExplanationTerm(correct >= 0 ? q.options().get(correct) : null);
		item.setExplanationMeaning(q.translation());
		item.setExplanationNote(q.explanation());
		return item;
	}

	/** A reading-comprehension question, shown with its passage; options lettered A–E like the exam items. */
	public static IssuedItem renderReading(PlannedUnit unit, ReadingItem r, String itemId) {
		IssuedItem item = new IssuedItem();
		item.setItemId(itemId);
		item.setType("READING");
		item.setTemplate(Template.READING_QUESTION.name());
		item.setReason(unit.reason().name());
		item.setExpectedRef(r.itemRef());
		item.setSkillKey(r.skillKey());
		item.setInstruction(READING_INSTRUCTION);
		item.setPrompt(r.question());
		item.setContextTitle(r.passageTitle());
		item.setContext(r.passageText());
		int count = Math.min(r.options().size(), LETTERS.length);
		for (int i = 0; i < count; i++) {
			item.getOptions().add(new IssuedOption(LETTERS[i], r.options().get(i), null, null));
		}
		item.setCorrectOptionId(LETTERS[r.correctIndex()]);
		item.setExplanationTerm(r.options().get(r.correctIndex()));
		return item;
	}

	/**
	 * Folds 4–5 concept units into one matching item ({@code MATCH_TERM_MEANING}
	 * or, with {@code byGroup}, {@code MATCH_CONJ_GROUP}). Units whose texts
	 * would clash are left out; empty when fewer than 4 fit.
	 */
	public static Optional<IssuedItem> renderMatching(List<PlannedUnit> units, Snapshot index, boolean byGroup,
			String itemId, Random rng) {
		List<IssuedPair> pairs = new ArrayList<>();
		List<String> meanings = new ArrayList<>();
		List<List<String>> pairSenses = new ArrayList<>();
		Set<String> lefts = new LinkedHashSet<>();
		Set<String> rights = new LinkedHashSet<>();
		for (PlannedUnit u : units) {
			if (pairs.size() == 5) {
				break;
			}
			ConceptItem c = index.byConceptKey().get(u.conceptKey());
			if (c == null) {
				continue;
			}
			String left = displayTerm(c);
			String right = byGroup ? c.group() : (c.meaning() == null ? "" : c.meaning().trim());
			if (blank(left) || blank(right) || !lefts.add(TextNorm.norm(left)) || rights.contains(TextNorm.norm(right))) {
				continue;
			}
			// Every sense (meaning, or group) of this term must differ from every other pair's right side, and vice
			// versa, or a second match would also be correct ("for" sits in two conjunction groups).
			List<String> senses = sensesOf(c, index, byGroup);
			boolean clash = false;
			for (int i = 0; i < meanings.size(); i++) {
				for (String sense : senses) {
					clash |= sameSense(sense, meanings.get(i), byGroup);
				}
				for (String other : pairSenses.get(i)) {
					clash |= sameSense(other, right, byGroup);
				}
			}
			if (clash) {
				lefts.remove(TextNorm.norm(left));
				continue;
			}
			rights.add(TextNorm.norm(right));
			meanings.add(right);
			pairSenses.add(senses);
			pairs.add(new IssuedPair(null, left, null, right, c.conceptKey(), c.skillKey(), u.reason().name(), null));
		}
		if (pairs.size() < 4) {
			return Optional.empty();
		}
		List<IssuedPair> leftOrder = WeightedSampler.shuffled(pairs, rng);
		for (int i = 0; i < leftOrder.size(); i++) {
			leftOrder.get(i).setLeftId("l" + (i + 1));
		}
		List<IssuedPair> rightOrder = WeightedSampler.shuffled(pairs, rng);
		for (int i = 0; i < rightOrder.size(); i++) {
			rightOrder.get(i).setRightId("r" + (i + 1));
		}
		IssuedItem item = new IssuedItem();
		item.setItemId(itemId);
		item.setType("MATCHING");
		item.setTemplate((byGroup ? Template.MATCH_CONJ_GROUP : Template.MATCH_TERM_MEANING).name());
		item.setReason(units.get(0).reason().name());
		item.setInstruction(MATCH_INSTRUCTION);
		item.setPairs(leftOrder);
		if (!TemplateValidator.validate(item, null).isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(item);
	}

	/** All meanings (or groups) of entries of this kind with the same term. */
	private static List<String> sensesOf(ConceptItem c, Snapshot index, boolean byGroup) {
		String term = TextNorm.norm(BlankMaker.cleanTerm(c.term()));
		List<String> senses = new ArrayList<>();
		for (ConceptItem other : index.ofKind(c.kind())) {
			if (TextNorm.norm(BlankMaker.cleanTerm(other.term())).equals(term)) {
				String sense = byGroup ? other.group() : other.meaning();
				if (sense != null && !sense.isBlank()) {
					senses.add(sense);
				}
			}
		}
		return senses;
	}

	private static boolean sameSense(String a, String b, boolean byGroup) {
		return byGroup ? TextNorm.norm(a).equals(TextNorm.norm(b)) : TextNorm.glossesOverlap(a, b);
	}

	static String displayTerm(ConceptItem c) {
		return c.term() == null ? "" : c.term().trim();
	}

	private static boolean blank(String s) {
		return s == null || s.isBlank();
	}
}
