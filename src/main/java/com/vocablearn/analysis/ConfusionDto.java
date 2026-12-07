package com.vocablearn.analysis;

import java.time.Instant;

/**
 * Two concepts the user mixes up, both directions merged.
 * {@code aExpectedCount}: times the answer was {@code a} and the user picked {@code b}; and vice versa.
 */
public record ConfusionDto(
		String kind,
		Side a,
		Side b,
		double strength,
		int count,
		int aExpectedCount,
		int bExpectedCount,
		Instant lastAt) {

	public record Side(String conceptKey, String term, String meaning, String skillLabel) {
	}
}
