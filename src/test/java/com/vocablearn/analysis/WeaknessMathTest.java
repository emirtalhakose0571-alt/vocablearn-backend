package com.vocablearn.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class WeaknessMathTest {

	private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

	private static UserConceptState fresh() {
		UserConceptState state = new UserConceptState();
		state.setDecayedAt(T0);
		return state;
	}

	@Test
	void freshNodeScoresThePrior() {
		assertThat(WeaknessMath.score(0, 0)).isCloseTo(0.30, within(1e-9));
		assertThat(fresh().weaknessAt(T0)).isCloseTo(0.30, within(1e-9));
	}

	@Test
	void workedExample_wrongWrongCorrectWrong() {
		UserConceptState s = fresh();
		double[] expected = {0.440, 0.525, 0.434, 0.503};
		boolean[] wrong = {true, true, false, true};
		for (int i = 0; i < wrong.length; i++) {
			s.observe(T0, WeaknessParams.GAMMA_CONCEPT, 1.0, wrong[i]);
			assertThat(s.getWeaknessScore()).as("answer %d", i + 1).isCloseTo(expected[i], within(1e-3));
		}
		assertThat(s.getAttempts()).isEqualTo(4);
		assertThat(s.getIncorrectCount()).isEqualTo(3);
		assertThat(s.getCorrectCount()).isEqualTo(1);

		// 30 days idle halves the evidence.
		Instant later = T0.plus(Duration.ofDays(30));
		assertThat(s.weaknessAt(later)).isCloseTo(0.432, within(1e-3));

		// A correct answer on that day.
		s.observe(later, WeaknessParams.GAMMA_CONCEPT, 1.0, false);
		assertThat(s.getWeaknessScore()).isCloseTo(0.358, within(1e-3));
	}

	@Test
	void skillGammaGivesSlowerChange() {
		UserSkillState s = new UserSkillState();
		s.setDecayedAt(T0);
		double[] expected = {0.440, 0.531, 0.450, 0.518};
		boolean[] wrong = {true, true, false, true};
		for (int i = 0; i < wrong.length; i++) {
			s.observe(T0, WeaknessParams.GAMMA_SKILL, 1.0, wrong[i]);
			assertThat(s.getWeaknessScore()).isCloseTo(expected[i], within(1e-3));
		}
	}

	@Test
	void collateralHalfWeightWrong_changesScoreButNotCounters() {
		UserConceptState s = fresh();
		s.observe(T0, WeaknessParams.GAMMA_CONCEPT, WeaknessParams.COLLATERAL_WEIGHT, true);
		assertThat(s.getWeaknessScore()).isCloseTo(0.378, within(1e-3));
		assertThat(s.getAttempts()).isZero();
		assertThat(s.getIncorrectCount()).isZero();
		assertThat(s.getLastWrongAt()).isEqualTo(T0);
	}

	@Test
	void negativeTimeGapIsTreatedAsZero() {
		assertThat(WeaknessMath.timeDecay(T0, T0.minus(Duration.ofDays(3)), 30)).isEqualTo(1.0);
	}

	@Test
	void manyWrongAnswersStayBelowOneAndEvidenceIsBounded() {
		UserConceptState s = fresh();
		for (int i = 0; i < 50; i++) {
			s.observe(T0, WeaknessParams.GAMMA_CONCEPT, 1.0, true);
		}
		assertThat(s.getWeaknessScore()).isLessThan(1.0).isGreaterThan(0.7);
		assertThat(s.getWTotal()).isLessThanOrEqualTo(1.0 / (1.0 - WeaknessParams.GAMMA_CONCEPT) + 1e-9);
	}

	@Test
	void status_thresholds() {
		assertThat(WeaknessMath.status(2, 0.9)).isEqualTo(WeaknessStatus.INSUFFICIENT_DATA);
		assertThat(WeaknessMath.status(3, 0.45)).isEqualTo(WeaknessStatus.WEAK);
		assertThat(WeaknessMath.status(3, 0.30)).isEqualTo(WeaknessStatus.OK);
		assertThat(WeaknessMath.status(3, 0.10)).isEqualTo(WeaknessStatus.STRONG);
	}

	@Test
	void srs_wrongResetsAndCorrectGrowsInterval() {
		UserConceptState s = fresh();
		s.schedule(T0, false);
		assertThat(s.getReps()).isZero();
		assertThat(s.getLapses()).isEqualTo(1);
		assertThat(s.getEase()).isCloseTo(2.3, within(1e-9));
		assertThat(s.getDueAt()).isEqualTo(T0.plus(Duration.ofMinutes(10)));

		Instant t = T0.plus(Duration.ofMinutes(10));
		s.schedule(t, true);
		assertThat(s.getIntervalDays()).isEqualTo(1);
		// Early correct (before due) does not move the schedule.
		Instant dueAfterFirst = s.getDueAt();
		s.schedule(t.plus(Duration.ofHours(1)), true);
		assertThat(s.getDueAt()).isEqualTo(dueAfterFirst);
		assertThat(s.getReps()).isEqualTo(1);

		s.schedule(dueAfterFirst, true);
		assertThat(s.getIntervalDays()).isEqualTo(3);
		double ease = s.getEase();
		s.schedule(s.getDueAt(), true);
		assertThat(s.getIntervalDays()).isCloseTo(3 * ease, within(1e-9));
	}

	@Test
	void srs_easeHasAFloor() {
		UserConceptState s = fresh();
		for (int i = 0; i < 10; i++) {
			s.schedule(T0, false);
		}
		assertThat(s.getEase()).isEqualTo(UserConceptState.MIN_EASE);
	}
}
