package com.vocablearn.adaptive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class WeightedSamplerTest {

	@Test
	void sameSeedSameSample_noDuplicates_kCapped() {
		List<Integer> items = List.of(1, 2, 3, 4, 5, 6);
		List<Integer> a = WeightedSampler.sample(items, i -> i, 4, new Random(3));
		List<Integer> b = WeightedSampler.sample(items, i -> i, 4, new Random(3));
		assertThat(a).isEqualTo(b).doesNotHaveDuplicates().hasSize(4);
		assertThat(WeightedSampler.sample(items, i -> 1, 10, new Random(1))).hasSize(6);
	}

	@Test
	void weakerSkillsAreDrawnProportionallyMoreOften() {
		double[] w = {AdaptiveParams.weight(0.60), AdaptiveParams.weight(0.30)};
		double[] p = WeightedSampler.mixedProbabilities(w, 0);
		Random rng = new Random(42);
		int[] hits = new int[2];
		for (int i = 0; i < 10_000; i++) {
			hits[WeightedSampler.drawIndex(p, rng)]++;
		}
		// (0.65/0.35)^2 ≈ 3.45 — the sharpening makes a 2x weaker skill ~3.5x more frequent.
		assertThat((double) hits[0] / hits[1]).isCloseTo(Math.pow(0.65 / 0.35, 2), within(0.4));
	}

	@Test
	void explorationKeepsEverySkillReachable() {
		double[] p = WeightedSampler.mixedProbabilities(new double[] {1.0, 0.0}, AdaptiveParams.ETA);
		assertThat(p[1]).isCloseTo(AdaptiveParams.ETA / 2, within(1e-9));
		assertThat(p[0] + p[1]).isCloseTo(1.0, within(1e-9));
	}
}
