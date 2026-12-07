package com.vocablearn.analysis;

/**
 * Serialises error analysis per user for the rest of the current transaction,
 * so two overlapping submits by the same user (double click, parallel quiz
 * posts) cannot both insert the same state row or overwrite each other.
 */
@FunctionalInterface
public interface UserAnswerLock {

	void lock(Long userId);
}
