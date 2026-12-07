package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.exercise.dto.ExerciseItemResultDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.OutcomeBuilder;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ItemOutcome;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Outcomes for the cross-category quizzes, where item ids and option ids are
 * both entry ids (id-equality grading). The submit payload already says which
 * entry was expected and which one was picked, so the confusion pair comes
 * for free; each entry is tagged with its own category.
 */
final class CategoryQuizOutcomes {

	private CategoryQuizOutcomes() {
	}

	/** Every entry id the submission mentions (expected and picked), for one batched lookup. */
	static Set<Long> referencedIds(ExerciseSubmissionDto submission) {
		Set<Long> ids = new HashSet<>();
		OutcomeBuilder.selectedByItemId(submission).forEach((itemId, selectedId) -> {
			addIfNumeric(ids, itemId);
			addIfNumeric(ids, selectedId);
		});
		return ids;
	}

	static <T> List<ItemOutcome> build(
			ExerciseSubmissionDto submission,
			ExerciseResultDto result,
			Map<Long, T> entriesById,
			Function<T, ConceptRef> refFor) {
		Map<String, String> selected = OutcomeBuilder.selectedByItemId(submission);
		List<ItemOutcome> outcomes = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (ExerciseItemResultDto itemResult : result.itemResults()) {
			if (!seen.add(itemResult.itemId())) {
				continue; // a repeated item counts once
			}
			T expected = entriesById.get(parse(itemResult.itemId()));
			if (expected == null) {
				continue;
			}
			ConceptRef concept = refFor.apply(expected);
			String selectedId = selected.get(itemResult.itemId());
			ConceptRef chosen = null;
			if (!itemResult.correct()) {
				T picked = entriesById.get(parse(selectedId));
				if (picked != null && picked != expected) {
					chosen = refFor.apply(picked);
				}
			}
			outcomes.add(new ItemOutcome(
					concept.conceptKey(), List.of(concept.skillKey()), concept, itemResult.correct(), chosen, selectedId));
		}
		return outcomes;
	}

	private static void addIfNumeric(Set<Long> ids, String value) {
		Long id = parse(value);
		if (id != null) {
			ids.add(id);
		}
	}

	private static Long parse(String value) {
		if (value == null) {
			return null;
		}
		try {
			return Long.valueOf(value);
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
