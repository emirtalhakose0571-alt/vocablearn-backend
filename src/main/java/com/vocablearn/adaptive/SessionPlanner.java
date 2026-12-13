package com.vocablearn.adaptive;

import com.vocablearn.adaptive.ContentIndex.ConceptItem;
import com.vocablearn.adaptive.ContentIndex.ExamItem;
import com.vocablearn.adaptive.ContentIndex.ReadingItem;
import com.vocablearn.adaptive.ContentIndex.Snapshot;
import com.vocablearn.adaptive.PlannedUnit.Reason;
import com.vocablearn.analysis.WeaknessQueryService.ConceptState;
import com.vocablearn.analysis.WeaknessQueryService.SkillWeakness;
import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.core.learning.SkillKeys;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Picks what one study session asks (design §3). Buckets are filled in the
 * order due → weak → new → exam; a bucket's shortfall moves to the next one.
 * Every candidate goes through {@code accept}, which renders it and says
 * whether it made it into the session (content that cannot be rendered is
 * simply skipped). Deterministic for the same inputs and {@link Random}.
 */
public final class SessionPlanner {

	/** Everything the planner reads; built by the service from the analysis read API. */
	public record Input(
			UserContext user,
			Snapshot index,
			List<SkillWeakness> weakSkills,
			Map<String, Double> skillWeights,
			Set<String> seenRecently,
			Set<String> seenThisMonth,
			int size,
			int dueBudget,
			Instant now) {
	}

	public record Plan(int due, int weak, int fresh, int exam, List<String> focusSkills) {
	}

	private static final String READING_ARM = "READING";

	private static final List<String> SET_KINDS = List.of(
			"GRAMMAR", "SENTENCE_COMPLETION", "TRANSLATION", "IRRELEVANT_SENTENCE", "PARAGRAPH_COMPLETION", "RESTATEMENT");

	private final Input in;
	private final Random rng;
	private final Predicate<PlannedUnit> accept;

	private final Set<String> usedConcepts = new HashSet<>();
	private final Set<String> usedTerms = new HashSet<>();
	private final Set<Long> usedQuestions = new HashSet<>();
	private final Set<Long> usedReading = new HashSet<>();
	/** At most one reading question per passage in a session: the passage text is long. */
	private final Set<Long> usedPassages = new HashSet<>();
	private final Map<String, Integer> perSkill = new HashMap<>();
	private final List<String> focusSkills = new ArrayList<>();
	private int accepted;

	public SessionPlanner(Input in, Random rng, Predicate<PlannedUnit> accept) {
		this.in = in;
		this.rng = rng;
		this.accept = accept;
	}

	public Plan run() {
		int n = in.size();
		int qExam = (int) Math.round(AdaptiveParams.SHARE_EXAM * n);
		int qNew = (int) Math.round(AdaptiveParams.SHARE_NEW * n);
		int qWeak = (int) Math.round(AdaptiveParams.SHARE_WEAK * n);
		int qDueFull = n - qExam - qNew - qWeak;
		int qDue = Math.min(qDueFull, Math.max(0, in.dueBudget()));

		int due = fillDue(qDue);
		int weak = fillWeak(qWeak + (qDueFull - due), true);
		int newQuota = qNew + (qWeak + qDueFull - due - weak);
		int fresh = fillNew(newQuota);
		int exam = fillExam(qExam + (newQuota - fresh));
		int missing = n - accepted;
		if (missing > 0) {
			fresh += fillNew(missing);
			missing = n - accepted;
		}
		if (missing > 0) {
			weak += fillWeak(missing, false);
			missing = n - accepted;
		}
		if (missing > 0) {
			fresh += fillAnyConcept(missing);
		}
		return new Plan(due, weak, fresh, exam, List.copyOf(focusSkills));
	}

	// ---- due (spaced repetition) ----------------------------------------------------------

	static double duePriority(ConceptState s, Instant now) {
		double overdueDays = Duration.between(s.dueAt(), now).toMinutes() / 1440.0;
		double rel = Math.min(Math.max(0, overdueDays) / Math.max(s.intervalDays(), 1), 3) / 3;
		return 0.50 * rel + 0.35 * s.weakness() + 0.15 * Math.min(s.lapses(), 5) / 5.0;
	}

	private int fillDue(int quota) {
		if (quota <= 0) {
			return 0;
		}
		List<ConceptState> due = new ArrayList<>();
		for (ConceptState s : in.user().states().values()) {
			if (s.attempts() > 0 && s.dueAt() != null && !s.dueAt().isAfter(in.now())) {
				due.add(s);
			}
		}
		due.sort(Comparator.comparingDouble((ConceptState s) -> -duePriority(s, in.now()))
				.thenComparing(ConceptState::conceptKey));
		int got = 0;
		for (ConceptState s : due) {
			if (got >= quota) {
				break;
			}
			if (skillFull(s.skillKey())) {
				continue;
			}
			PlannedUnit unit = dueUnit(s);
			if (unit != null && tryAccept(unit)) {
				got++;
			}
		}
		return got;
	}

	/** Content-backed concepts are asked directly; grammar forms / modal words through a matching past-exam question. */
	private PlannedUnit dueUnit(ConceptState s) {
		String kind = s.kind();
		if (ConceptKeys.FORM.equals(kind) || ConceptKeys.MODAL_WORD.equals(kind)) {
			String code = s.conceptKey().substring(s.conceptKey().indexOf(':') + 1);
			List<ExamItem> pool = (ConceptKeys.FORM.equals(kind) ? in.index().examByForm() : in.index().examByModalWord())
					.getOrDefault(code, List.of());
			List<ExamItem> fresh = examPool(pool); // falls back to questions seen this month
			if (fresh.isEmpty()) {
				return null;
			}
			ExamItem q = fresh.get(rng.nextInt(fresh.size()));
			return PlannedUnit.exam(Reason.DUE, q.id(), s.skillKey());
		}
		if (!in.index().byConceptKey().containsKey(s.conceptKey())) {
			return null;
		}
		return PlannedUnit.concept(Reason.DUE, s.conceptKey(), s.skillKey(), s.reps(), s.lapses());
	}

	// ---- weak skills ------------------------------------------------------------------------

	private int fillWeak(int quota, boolean requireWeak) {
		if (quota <= 0) {
			return 0;
		}
		Set<String> supported = in.index().supportedSkills();
		List<SkillWeakness> skills = new ArrayList<>();
		for (SkillWeakness s : in.weakSkills()) {
			if (supported.contains(s.skillKey()) && (!requireWeak || s.weakness() >= AdaptiveParams.WEAK_MIN)) {
				skills.add(s);
			}
		}
		skills.sort(Comparator.comparing(SkillWeakness::skillKey));
		int got = 0;
		while (got < quota && !skills.isEmpty()) {
			double[] w = new double[skills.size()];
			for (int i = 0; i < w.length; i++) {
				w[i] = AdaptiveParams.weight(skills.get(i).weakness());
			}
			int idx = WeightedSampler.drawIndex(WeightedSampler.mixedProbabilities(w, AdaptiveParams.ETA), rng);
			SkillWeakness skill = skills.get(idx);
			PlannedUnit unit = skillFull(skill.skillKey()) ? null : weakUnit(skill.skillKey());
			if (unit == null) {
				skills.remove(idx);
				continue;
			}
			got++;
			if (!focusSkills.contains(skill.skillKey()) && focusSkills.size() < 3) {
				focusSkills.add(skill.skillKey());
			}
		}
		return got;
	}

	/** Draws and accepts one unit inside a weak skill, or returns null when the skill has nothing left. */
	private PlannedUnit weakUnit(String skillKey) {
		List<ConceptItem> concepts = in.index().conceptsBySkill().get(skillKey);
		if (concepts != null) {
			List<ConceptItem> pool = new ArrayList<>();
			for (ConceptItem c : concepts) {
				if (conceptAvailable(c) && !in.seenRecently().contains(c.conceptKey())) {
					pool.add(c);
				}
			}
			while (!pool.isEmpty()) {
				ConceptItem c = WeightedSampler.pickOne(pool,
						x -> AdaptiveParams.weight(in.user().weakness(x.conceptKey())), rng);
				pool.remove(c);
				ConceptState st = in.user().state(c.conceptKey());
				PlannedUnit unit = PlannedUnit.concept(Reason.WEAK, c.conceptKey(), c.skillKey(),
						st == null ? 0 : st.reps(), st == null ? 0 : st.lapses());
				if (tryAccept(unit)) {
					return unit;
				}
			}
			return null;
		}
		List<ReadingItem> reading = readingPool(in.index().readingBySkill().getOrDefault(skillKey, List.of()));
		while (!reading.isEmpty()) {
			ReadingItem r = reading.remove(rng.nextInt(reading.size()));
			PlannedUnit unit = PlannedUnit.reading(Reason.WEAK, r.id(), skillKey);
			if (tryAccept(unit)) {
				return unit;
			}
		}
		List<ExamItem> exams = examPool(in.index().examBySkill().getOrDefault(skillKey, List.of()));
		while (!exams.isEmpty()) {
			ExamItem q = exams.remove(rng.nextInt(exams.size()));
			PlannedUnit unit = PlannedUnit.exam(Reason.WEAK, q.id(), skillKey);
			if (tryAccept(unit)) {
				return unit;
			}
		}
		return null;
	}

	// ---- new material -----------------------------------------------------------------------

	private int fillNew(int quota) {
		if (quota <= 0) {
			return 0;
		}
		int got = 0;
		// Concepts the user picked as a wrong answer but was never asked come first.
		List<ConceptState> collateral = new ArrayList<>();
		for (ConceptState s : in.user().states().values()) {
			if (s.attempts() == 0 && in.index().byConceptKey().containsKey(s.conceptKey())) {
				collateral.add(s);
			}
		}
		collateral.sort(Comparator.comparingDouble((ConceptState s) -> -s.weakness()).thenComparing(ConceptState::conceptKey));
		for (ConceptState s : collateral) {
			if (got >= quota) {
				return got;
			}
			ConceptItem c = in.index().byConceptKey().get(s.conceptKey());
			if (conceptAvailable(c) && !in.seenRecently().contains(c.conceptKey())
					&& tryAccept(PlannedUnit.concept(Reason.NEW, c.conceptKey(), c.skillKey(), 0, 0))) {
				got++;
			}
		}

		List<String> kinds = new ArrayList<>(List.of(ConceptKeys.VOCAB, ConceptKeys.CONJUNCTION, ConceptKeys.MODAL));
		while (got < quota && !kinds.isEmpty()) {
			String kind = WeightedSampler.pickOne(kinds, k -> switch (k) {
				case "vocab" -> AdaptiveParams.W_NEW_VOCAB;
				case "conj" -> AdaptiveParams.W_NEW_CONJ;
				default -> AdaptiveParams.W_NEW_MODAL;
			}, rng);
			if (newUnitOfKind(kind)) {
				got++;
			} else {
				kinds.remove(kind);
			}
		}
		return got;
	}

	private boolean unseen(ConceptItem c) {
		ConceptState s = in.user().state(c.conceptKey());
		return (s == null || s.attempts() == 0) && conceptAvailable(c) && !in.seenRecently().contains(c.conceptKey());
	}

	/** Vocabulary: next unseen word of the earliest passage with unseen words. Conj/modal: weak category's first unseen entry. */
	private boolean newUnitOfKind(String kind) {
		List<ConceptItem> all = in.index().ofKind(kind);
		if (ConceptKeys.VOCAB.equals(kind)) {
			for (ConceptItem c : all) { // sorted by passage order, then word order
				if (unseen(c) && tryAccept(PlannedUnit.concept(Reason.NEW, c.conceptKey(), c.skillKey(), 0, 0))) {
					return true;
				}
			}
			return false;
		}
		Map<String, List<ConceptItem>> byCategory = new java.util.TreeMap<>();
		for (ConceptItem c : all) {
			if (unseen(c)) {
				byCategory.computeIfAbsent(c.skillKey(), k -> new ArrayList<>()).add(c);
			}
		}
		List<String> categories = new ArrayList<>(byCategory.keySet());
		while (!categories.isEmpty()) {
			String cat = WeightedSampler.pickOne(categories,
					k -> AdaptiveParams.weight(in.skillWeights().getOrDefault(k, AdaptiveParams.PRIOR)), rng);
			for (ConceptItem c : byCategory.get(cat)) {
				if (tryAccept(PlannedUnit.concept(Reason.NEW, c.conceptKey(), c.skillKey(), 0, 0))) {
					return true;
				}
			}
			categories.remove(cat);
		}
		return false;
	}

	private int fillAnyConcept(int quota) {
		int got = 0;
		for (ConceptItem c : WeightedSampler.shuffled(new ArrayList<>(in.index().byConceptKey().values()), rng)) {
			if (got >= quota) {
				break;
			}
			ConceptState st = in.user().state(c.conceptKey());
			if (conceptAvailable(c) && tryAccept(PlannedUnit.concept(Reason.NEW, c.conceptKey(), c.skillKey(),
					st == null ? 0 : st.reps(), st == null ? 0 : st.lapses()))) {
				got++;
			}
		}
		return got;
	}

	// ---- past-exam questions ----------------------------------------------------------------

	private int fillExam(int quota) {
		int got = 0;
		List<String> arms = new ArrayList<>();
		for (String kind : SET_KINDS) {
			if (!in.index().examBySetKind().getOrDefault(kind, List.of()).isEmpty()) {
				arms.add(kind);
			}
		}
		if (!in.index().readingById().isEmpty()) {
			arms.add(READING_ARM);
		}
		while (got < quota && !arms.isEmpty()) {
			String arm = WeightedSampler.pickOne(arms, a -> AdaptiveParams.weight(armWeakness(a)), rng);
			if (READING_ARM.equals(arm)) {
				if (readingExamUnit()) {
					got++;
				} else {
					arms.remove(arm);
				}
				continue;
			}
			List<ExamItem> pool = examPool(in.index().examBySetKind().get(arm));
			boolean ok = false;
			while (!pool.isEmpty() && !ok) {
				ExamItem q = "GRAMMAR".equals(arm)
						? WeightedSampler.pickOne(pool, x -> AdaptiveParams.weight(meanWeight(x.skillKeys())), rng)
						: pool.get(rng.nextInt(pool.size()));
				pool.remove(q);
				ok = tryAccept(PlannedUnit.exam(Reason.EXAM, q.id(), q.skillKeys().isEmpty() ? null : q.skillKeys().get(0)));
			}
			if (ok) {
				got++;
			} else {
				arms.remove(arm);
			}
		}
		return got;
	}

	/** A reading question for the exam share, drawn by the weakness of its question type. */
	private boolean readingExamUnit() {
		List<ReadingItem> pool = readingPool(new ArrayList<>(in.index().readingById().values()));
		while (!pool.isEmpty()) {
			ReadingItem r = WeightedSampler.pickOne(pool,
					x -> AdaptiveParams.weight(in.skillWeights().getOrDefault(x.skillKey(), AdaptiveParams.PRIOR)), rng);
			pool.remove(r);
			if (tryAccept(PlannedUnit.reading(Reason.EXAM, r.id(), r.skillKey()))) {
				return true;
			}
		}
		return false;
	}

	private double armWeakness(String setKind) {
		if (READING_ARM.equals(setKind)) {
			List<String> readingKeys = new ArrayList<>(in.index().readingBySkill().keySet());
			return meanWeight(readingKeys);
		}
		if (!"GRAMMAR".equals(setKind)) {
			return in.skillWeights().getOrDefault(SkillKeys.exam(setKind), AdaptiveParams.PRIOR);
		}
		List<String> grammarKeys = in.index().examBySkill().keySet().stream()
				.filter(k -> k.startsWith(SkillKeys.GRAMMAR + ".")).toList();
		return meanWeight(grammarKeys);
	}

	private double meanWeight(List<String> keys) {
		if (keys.isEmpty()) {
			return AdaptiveParams.PRIOR;
		}
		double sum = 0;
		for (String k : keys) {
			sum += in.skillWeights().getOrDefault(k, AdaptiveParams.PRIOR);
		}
		return sum / keys.size();
	}

	/** Unused questions not seen in the last 30 days; if that leaves nothing, any unused one. */
	private List<ExamItem> examPool(List<ExamItem> all) {
		List<ExamItem> fresh = new ArrayList<>();
		List<ExamItem> unused = new ArrayList<>();
		for (ExamItem q : all) {
			if (!usedQuestions.contains(q.id())) {
				unused.add(q);
				if (!seenExam(q.id(), in.seenThisMonth())) {
					fresh.add(q);
				}
			}
		}
		return fresh.isEmpty() ? unused : fresh;
	}

	/** Unused reading questions of passages not used yet, not seen in the last 30 days; else any such one. */
	private List<ReadingItem> readingPool(List<ReadingItem> all) {
		List<ReadingItem> fresh = new ArrayList<>();
		List<ReadingItem> unused = new ArrayList<>();
		for (ReadingItem r : all) {
			if (!usedReading.contains(r.id()) && !usedPassages.contains(r.passageId())) {
				unused.add(r);
				if (!in.seenThisMonth().contains(r.itemRef())) {
					fresh.add(r);
				}
			}
		}
		return fresh.isEmpty() ? unused : fresh;
	}

	private static boolean seenExam(long questionId, Set<String> refs) {
		String prefix = "quizq:" + questionId + "#";
		for (String r : refs) {
			if (r.startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}

	// ---- bookkeeping ------------------------------------------------------------------------

	private boolean conceptAvailable(ConceptItem c) {
		return !usedConcepts.contains(c.conceptKey()) && !usedTerms.contains(TextNorm.norm(BlankMaker.cleanTerm(c.term())));
	}

	private boolean skillFull(String skillKey) {
		return skillKey != null && perSkill.getOrDefault(skillKey, 0) >= AdaptiveParams.MAX_PER_SKILL;
	}

	private boolean tryAccept(PlannedUnit unit) {
		if (accepted >= in.size()) {
			return false;
		}
		if (unit.isReading()) {
			ReadingItem r = in.index().readingById().get(unit.readingQuestionId());
			if (r == null || usedReading.contains(r.id()) || usedPassages.contains(r.passageId())
					|| usedReading.size() >= AdaptiveParams.maxReading(in.size())) {
				return false;
			}
		} else if (unit.isExam()) {
			if (usedQuestions.contains(unit.quizQuestionId())) {
				return false;
			}
		} else {
			ConceptItem c = in.index().byConceptKey().get(unit.conceptKey());
			if (c == null || !conceptAvailable(c)) {
				return false;
			}
		}
		if (!accept.test(unit)) {
			return false;
		}
		if (unit.isReading()) {
			usedReading.add(unit.readingQuestionId());
			usedPassages.add(in.index().readingById().get(unit.readingQuestionId()).passageId());
		} else if (unit.isExam()) {
			usedQuestions.add(unit.quizQuestionId());
		} else {
			ConceptItem c = in.index().byConceptKey().get(unit.conceptKey());
			usedConcepts.add(c.conceptKey());
			usedTerms.add(TextNorm.norm(BlankMaker.cleanTerm(c.term())));
		}
		if (unit.skillKey() != null) {
			perSkill.merge(unit.skillKey(), 1, Integer::sum);
		}
		accepted++;
		return true;
	}
}
