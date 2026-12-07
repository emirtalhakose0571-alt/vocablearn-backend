package com.vocablearn.exercise.engine;

import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.Learnable;
import com.vocablearn.exercise.dto.ExerciseAnswerDto;
import com.vocablearn.exercise.dto.ExerciseItemResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.dto.MatchAnswerDto;
import com.vocablearn.exercise.dto.TypingAnswerDto;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ItemOutcome;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Turns a graded submission over a list of {@link Learnable}s into
 * {@link ItemOutcome}s for the analysis event, including which other item the
 * user confused the correct one with. Shared by every Strategy-based game
 * (passage vocabulary, conjunction categories).
 */
public final class OutcomeBuilder {

	private OutcomeBuilder() {
	}

	/** itemId -&gt; what the user picked/typed: MC/fill-blank option id, matching right id, or typed text. */
	public static Map<String, String> selectedByItemId(ExerciseSubmissionDto submission) {
		Map<String, String> selected = new HashMap<>();
		if (submission.answers() != null) {
			for (ExerciseAnswerDto a : submission.answers()) {
				selected.put(a.itemId(), a.selectedOptionId());
			}
		}
		if (submission.matchAnswers() != null) {
			for (MatchAnswerDto a : submission.matchAnswers()) {
				selected.put(a.leftId(), a.rightId());
			}
		}
		if (submission.typingAnswers() != null) {
			for (TypingAnswerDto a : submission.typingAnswers()) {
				selected.put(a.itemId(), a.typedText());
			}
		}
		return selected;
	}

	/**
	 * @param refFor builds the concept reference (key + skill) for an item of this set
	 */
	public static List<ItemOutcome> build(
			List<? extends Learnable> items,
			ExerciseType type,
			ExerciseSubmissionDto submission,
			List<ExerciseItemResultDto> itemResults,
			Function<Learnable, ConceptRef> refFor) {
		Map<String, Learnable> byId = new LinkedHashMap<>();
		for (Learnable item : items) {
			byId.put(item.getLearnableId().toString(), item);
		}
		Map<String, String> selected = selectedByItemId(submission);

		List<ItemOutcome> outcomes = new ArrayList<>();
		for (ExerciseItemResultDto result : itemResults) {
			Learnable item = byId.get(result.itemId());
			if (item == null) {
				continue;
			}
			ConceptRef concept = refFor.apply(item);
			String answer = selected.get(result.itemId());
			ConceptRef chosen = null;
			if (!result.correct() && answer != null) {
				Learnable other = type == ExerciseType.TYPING
						? findByTypedTerm(items, answer, item)
						: byId.get(answer);
				if (other != null && other != item) {
					chosen = refFor.apply(other);
				}
			}
			outcomes.add(new ItemOutcome(
					concept.conceptKey(), List.of(concept.skillKey()), concept, result.correct(), chosen, truncate(answer)));
		}
		return outcomes;
	}

	private static Learnable findByTypedTerm(List<? extends Learnable> items, String typed, Learnable expected) {
		String normalizedTyped = normalize(typed);
		if (normalizedTyped.isEmpty()) {
			return null;
		}
		for (Learnable candidate : items) {
			if (candidate != expected && normalize(ExerciseSupport.primaryTerm(candidate.getTerm())).equals(normalizedTyped)) {
				return candidate;
			}
		}
		return null;
	}

	private static String normalize(String text) {
		return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
	}

	static String truncate(String text) {
		return text == null || text.length() <= 255 ? text : text.substring(0, 255);
	}
}
