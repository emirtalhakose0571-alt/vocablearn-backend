package com.vocablearn.adaptive;

/**
 * One thing the planner decided to ask: a concept (vocab / conj / modal) or
 * a past-exam question or a reading-comprehension question. {@code reps}/{@code lapses} drive the template ladder.
 */
public record PlannedUnit(Reason reason, String conceptKey, String skillKey, Long quizQuestionId,
		Long readingQuestionId, int reps, int lapses) {

	public enum Reason { DUE, WEAK, NEW, EXAM }

	public static PlannedUnit concept(Reason reason, String conceptKey, String skillKey, int reps, int lapses) {
		return new PlannedUnit(reason, conceptKey, skillKey, null, null, reps, lapses);
	}

	public static PlannedUnit exam(Reason reason, long quizQuestionId, String skillKey) {
		return new PlannedUnit(reason, null, skillKey, quizQuestionId, null, 0, 0);
	}

	/** A reading-comprehension question of a passage (asked with the passage text). */
	public static PlannedUnit reading(Reason reason, long questionId, String skillKey) {
		return new PlannedUnit(reason, null, skillKey, null, questionId, 0, 0);
	}

	public boolean isReading() {
		return readingQuestionId != null;
	}

	public boolean isExam() {
		return quizQuestionId != null;
	}
}
