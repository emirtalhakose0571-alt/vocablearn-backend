package com.vocablearn.adaptive;

/**
 * One thing the planner decided to ask: a concept (vocab / conj / modal) or
 * a past-exam question. {@code reps}/{@code lapses} drive the template ladder.
 */
public record PlannedUnit(Reason reason, String conceptKey, String skillKey, Long quizQuestionId, int reps, int lapses) {

	public enum Reason { DUE, WEAK, NEW, EXAM }

	public static PlannedUnit concept(Reason reason, String conceptKey, String skillKey, int reps, int lapses) {
		return new PlannedUnit(reason, conceptKey, skillKey, null, reps, lapses);
	}

	public static PlannedUnit exam(Reason reason, long quizQuestionId, String skillKey) {
		return new PlannedUnit(reason, null, skillKey, quizQuestionId, 0, 0);
	}

	public boolean isExam() {
		return quizQuestionId != null;
	}
}
