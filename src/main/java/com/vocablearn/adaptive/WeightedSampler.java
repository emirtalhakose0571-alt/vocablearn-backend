package com.vocablearn.adaptive;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.function.ToDoubleFunction;

/** Seeded weighted sampling helpers. Pure; callers pass items in a stable order. */
public final class WeightedSampler {

	private WeightedSampler() {
	}

	/** k items without replacement, probability proportional to weight (Efraimidis–Spirakis keys). */
	public static <T> List<T> sample(List<T> items, ToDoubleFunction<T> weight, int k, Random rng) {
		record Keyed<T>(T item, double key) {
		}
		List<Keyed<T>> keyed = new ArrayList<>(items.size());
		for (T item : items) {
			double w = Math.max(1e-9, weight.applyAsDouble(item));
			keyed.add(new Keyed<>(item, Math.pow(rng.nextDouble(), 1.0 / w)));
		}
		keyed.sort(Comparator.comparingDouble((Keyed<T> x) -> x.key()).reversed());
		List<T> out = new ArrayList<>();
		for (int i = 0; i < Math.min(k, keyed.size()); i++) {
			out.add(keyed.get(i).item());
		}
		return out;
	}

	/** One item drawn proportionally to weight, or null if the list is empty. */
	public static <T> T pickOne(List<T> items, ToDoubleFunction<T> weight, Random rng) {
		if (items.isEmpty()) {
			return null;
		}
		double total = 0;
		for (T item : items) {
			total += Math.max(0, weight.applyAsDouble(item));
		}
		if (total <= 0) {
			return items.get(rng.nextInt(items.size()));
		}
		double r = rng.nextDouble() * total;
		for (T item : items) {
			r -= Math.max(0, weight.applyAsDouble(item));
			if (r < 0) {
				return item;
			}
		}
		return items.get(items.size() - 1);
	}

	/**
	 * Skill draw probabilities: (1 − eta)·w_s/Σw + eta/|S|. Returned in the
	 * input order; sums to 1 for a non-empty input.
	 */
	public static double[] mixedProbabilities(double[] weights, double eta) {
		double[] p = new double[weights.length];
		if (weights.length == 0) {
			return p;
		}
		double total = 0;
		for (double w : weights) {
			total += w;
		}
		for (int i = 0; i < weights.length; i++) {
			double share = total > 0 ? weights[i] / total : 1.0 / weights.length;
			p[i] = (1 - eta) * share + eta / weights.length;
		}
		return p;
	}

	public static int drawIndex(double[] probabilities, Random rng) {
		double r = rng.nextDouble();
		for (int i = 0; i < probabilities.length; i++) {
			r -= probabilities[i];
			if (r < 0) {
				return i;
			}
		}
		return probabilities.length - 1;
	}

	/** Seeded Fisher–Yates shuffle (copy). */
	public static <T> List<T> shuffled(List<T> items, Random rng) {
		List<T> out = new ArrayList<>(items);
		for (int i = out.size() - 1; i > 0; i--) {
			int j = rng.nextInt(i + 1);
			T t = out.get(i);
			out.set(i, out.get(j));
			out.set(j, t);
		}
		return out;
	}
}
