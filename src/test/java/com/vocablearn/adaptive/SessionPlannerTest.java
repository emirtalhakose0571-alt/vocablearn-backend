package com.vocablearn.adaptive;

import static org.assertj.core.api.Assertions.assertThat;

import com.vocablearn.adaptive.ContentIndex.ConceptItem;
import com.vocablearn.adaptive.ContentIndex.ExamItem;
import com.vocablearn.adaptive.ContentIndex.Snapshot;
import com.vocablearn.adaptive.PlannedUnit.Reason;
import com.vocablearn.analysis.WeaknessQueryService.ConceptState;
import com.vocablearn.analysis.WeaknessQueryService.SkillWeakness;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SessionPlannerTest {

	private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

	private final Snapshot index;

	SessionPlannerTest() {
		List<ConceptItem> concepts = new ArrayList<>();
		for (int p = 1; p <= 6; p++) {
			for (int w = 1; w <= 6; w++) {
				long id = p * 100L + w;
				concepts.add(Fixtures.vocab(id, p, "word" + id, "anlam" + id, null));
			}
		}
		concepts.addAll(Fixtures.conjunctions());
		List<ExamItem> exams = new ArrayList<>();
		for (int i = 1; i <= 12; i++) {
			exams.add(Fixtures.exam(i, "RESTATEMENT", List.of("exam.restatement"), Set.of(), Set.of()));
		}
		exams.add(Fixtures.exam(50, "GRAMMAR", List.of("grammar.tense.past_perfect"), Set.of("past_perfect"), Set.of()));
		exams.add(Fixtures.exam(51, "GRAMMAR", List.of("grammar.modal.perfect"), Set.of("modal_have_v3"), Set.of("must")));
		index = Fixtures.snapshot(concepts, exams, List.of());
	}

	private record Result(SessionPlanner.Plan plan, List<PlannedUnit> units) {
	}

	private Result plan(List<ConceptState> states, List<SkillWeakness> weak, Set<String> recent, int size, int dueBudget,
			long seed) {
		UserContext user = new UserContext(7L, states, k -> List.of());
		Map<String, Double> weights = new HashMap<>();
		weak.forEach(s -> weights.put(s.skillKey(), s.weakness()));
		SessionPlanner.Input in = new SessionPlanner.Input(user, index, weak, weights, recent, recent, size, dueBudget, NOW);
		List<PlannedUnit> units = new ArrayList<>();
		SessionPlanner.Plan plan = new SessionPlanner(in, new Random(seed), u -> units.add(u)).run();
		return new Result(plan, units);
	}

	private static ConceptState due(String key, String skill, double weakness, int lapses, double interval, Duration late) {
		return Fixtures.state(key, skill, weakness, 3, 1, lapses, interval, NOW.minus(late));
	}

	private List<ConceptState> manyDue() {
		List<ConceptState> states = new ArrayList<>();
		for (int p = 1; p <= 6; p++) {
			for (int w = 1; w <= 3; w++) {
				states.add(due("vocab:" + (p * 100 + w), "vocab.passage." + p, 0.5, 1, 1, Duration.ofDays(1)));
			}
		}
		return states;
	}

	private static SkillWeakness skill(String key, double weakness) {
		return new SkillWeakness(key, weakness, 0.5, 5, NOW);
	}

	@Test
	void quotasForFifteen() {
		Result r = plan(manyDue(), List.of(skill("vocab.passage.5", 0.6), skill("vocab.passage.6", 0.5)), Set.of(), 15, 40, 1);
		assertThat(r.units()).hasSize(15);
		assertThat(r.plan().due()).isEqualTo(6);
		assertThat(r.plan().weak()).isEqualTo(4);
		assertThat(r.plan().fresh()).isEqualTo(2);
		assertThat(r.plan().exam()).isEqualTo(3);
	}

	@Test
	void coldStart_onlyNewAndExam() {
		Result r = plan(List.of(), List.of(), Set.of(), 15, 40, 2);
		assertThat(r.units()).hasSize(15).noneMatch(u -> u.reason() == Reason.DUE || u.reason() == Reason.WEAK);
		assertThat(r.plan().exam()).isEqualTo(3);
		// New vocabulary starts at the first passage.
		assertThat(r.units()).filteredOn(u -> u.conceptKey() != null && u.conceptKey().startsWith("vocab:"))
				.first().extracting(PlannedUnit::conceptKey).isEqualTo("vocab:101");
	}

	@Test
	void dailyCapReached_noDueUnits() {
		Result r = plan(manyDue(), List.of(), Set.of(), 15, 0, 3);
		assertThat(r.units()).hasSize(15).noneMatch(u -> u.reason() == Reason.DUE);
	}

	@Test
	void atMostThreePerSkill_andNoDuplicates() {
		Result r = plan(manyDue(), List.of(skill("vocab.passage.1", 0.9)), Set.of(), 30, 40, 4);
		Map<String, Integer> perSkill = new HashMap<>();
		r.units().stream().filter(u -> u.reason() != Reason.NEW && u.reason() != Reason.EXAM)
				.forEach(u -> perSkill.merge(u.skillKey(), 1, Integer::sum));
		assertThat(perSkill.values()).allSatisfy(n -> assertThat(n).isLessThanOrEqualTo(3));
		assertThat(r.units().stream().filter(u -> u.conceptKey() != null).map(PlannedUnit::conceptKey))
				.doesNotHaveDuplicates();
	}

	@Test
	void duePriority_lateWeakAndLapsedFirst() {
		ConceptState onTime = due("vocab:101", "vocab.passage.1", 0.3, 0, 10, Duration.ofHours(1));
		ConceptState veryLate = due("vocab:102", "vocab.passage.1", 0.3, 0, 1, Duration.ofDays(3));
		ConceptState lapsed = due("vocab:103", "vocab.passage.1", 0.7, 5, 10, Duration.ofHours(1));
		assertThat(SessionPlanner.duePriority(veryLate, NOW)).isGreaterThan(SessionPlanner.duePriority(onTime, NOW));
		assertThat(SessionPlanner.duePriority(lapsed, NOW)).isGreaterThan(SessionPlanner.duePriority(onTime, NOW));
	}

	@Test
	void grammarFormsAndModalWordsAreReviewedThroughPastExamQuestions() {
		List<ConceptState> states = List.of(
				due("form:past_perfect", "grammar.tense.past_perfect", 0.6, 1, 0, Duration.ofHours(1)),
				due("mword:must", "grammar.modal", 0.6, 1, 0, Duration.ofHours(1)),
				due("form:unknown_code", "grammar.tense.x", 0.9, 3, 0, Duration.ofHours(1)));
		Result r = plan(states, List.of(), Set.of(), 15, 40, 5);
		List<PlannedUnit> dueUnits = r.units().stream().filter(u -> u.reason() == Reason.DUE).toList();
		assertThat(dueUnits).hasSize(2).allMatch(PlannedUnit::isExam);
		assertThat(dueUnits).extracting(PlannedUnit::quizQuestionId).containsExactlyInAnyOrder(50L, 51L);
	}

	@Test
	void collateralOnlyRowsAreNeverDue_butComeFirstAsNew() {
		ConceptState collateral = Fixtures.state("vocab:404", "vocab.passage.4", 0.4, 0, 0, 0, 0, NOW.minusSeconds(60));
		Result r = plan(List.of(collateral), List.of(), Set.of(), 10, 40, 6);
		assertThat(r.units()).noneMatch(u -> u.reason() == Reason.DUE);
		assertThat(r.units()).filteredOn(u -> u.reason() == Reason.NEW).first()
				.extracting(PlannedUnit::conceptKey).isEqualTo("vocab:404");
	}

	@Test
	void recentlySeenConceptsAreNotPickedAsWeakOrNew() {
		Result r = plan(List.of(), List.of(skill("vocab.passage.1", 0.9)), Set.of("vocab:101", "vocab:102"), 15, 40, 7);
		assertThat(r.units()).extracting(PlannedUnit::conceptKey).doesNotContain("vocab:101", "vocab:102");
	}

	@Test
	void whenNothingIsNewLeft_examQuestionsFillTheGap() {
		List<ConceptState> seen = new ArrayList<>();
		for (ConceptItem c : index.byConceptKey().values()) {
			seen.add(Fixtures.state(c.conceptKey(), c.skillKey(), 0.1, 3, 2, 0, 5, NOW.plus(Duration.ofDays(3))));
		}
		Result r = plan(seen, List.of(), Set.of(), 10, 40, 8);
		assertThat(r.plan().fresh()).isZero();
		assertThat(r.plan().exam()).isGreaterThan(2);
	}

	@Test
	void sameSeedSamePlan() {
		List<SkillWeakness> weak = List.of(skill("vocab.passage.2", 0.6), skill("conj.cat.1", 0.5));
		assertThat(plan(manyDue(), weak, Set.of(), 15, 40, 11).units())
				.isEqualTo(plan(manyDue(), weak, Set.of(), 15, 40, 11).units());
	}
}
