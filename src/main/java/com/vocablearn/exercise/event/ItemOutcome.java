package com.vocablearn.exercise.event;

/** Result of a single graded item: which content item it was and whether the user got it right. */
public record ItemOutcome(Long itemId, boolean correct) {
}
