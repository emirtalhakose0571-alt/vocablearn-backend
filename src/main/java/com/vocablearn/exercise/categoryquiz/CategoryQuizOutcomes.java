package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.exercise.categoryquiz.IssuedQuizSupport.GradedItem;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ItemOutcome;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Outcomes for the cross-category quizzes, built from the server's own
 * record of what was asked ({@link GradedItem}), never from client ids.
 * The expected entry and the picked one give the confusion pair; each entry
 * is tagged with its own category.
 */
final class CategoryQuizOutcomes {

	private CategoryQuizOutcomes() {
	}

	/** Every entry id the graded items mention (expected and picked), for one batched lookup. */
	static Set<Long> referencedIds(List<GradedItem> items) {
		Set<Long> ids = new HashSet<>();
		for (GradedItem item : items) {
			if (item.expectedEntryId() != null) {
				ids.add(item.expectedEntryId());
			}
			if (item.selectedEntryId() != null) {
				ids.add(item.selectedEntryId());
			}
		}
		return ids;
	}

	static <T> List<ItemOutcome> build(List<GradedItem> items, Map<Long, T> entriesById, Function<T, ConceptRef> refFor) {
		List<ItemOutcome> outcomes = new ArrayList<>();
		for (GradedItem item : items) {
			T expected = entriesById.get(item.expectedEntryId());
			if (expected == null) {
				continue;
			}
			ConceptRef concept = refFor.apply(expected);
			ConceptRef chosen = null;
			if (!item.correct()) {
				T picked = entriesById.get(item.selectedEntryId());
				if (picked != null && picked != expected) {
					chosen = refFor.apply(picked);
				}
			}
			outcomes.add(new ItemOutcome(concept.conceptKey(), List.of(concept.skillKey()), concept, item.correct(), chosen,
					item.selectedEntryId() == null ? null : item.selectedEntryId().toString()));
		}
		return outcomes;
	}
}
