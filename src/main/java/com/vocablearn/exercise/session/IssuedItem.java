package com.vocablearn.exercise.session;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One issued question. {@code correctOptionId} (choice items) or the pairs'
 * own left/right ids (matching) are the answer key. {@code expectedRef}
 * carries producer-specific data, e.g. the entity id the category quizzes
 * asked about.
 */
@Data
@NoArgsConstructor
public class IssuedItem {

	private String itemId;
	private String type;
	private String template;
	private String reason;
	private String conceptKey;
	private String skillKey;
	private Long quizQuestionId;
	private String expectedRef;
	private String instruction;
	private String prompt;
	private String hint;
	/** Reading items: the passage the question is about (title + text). */
	private String contextTitle;
	private String context;
	private String skillLabel;
	private String correctOptionId;
	private List<IssuedOption> options = new ArrayList<>();
	private List<IssuedPair> pairs = new ArrayList<>();
	private String explanationTerm;
	private String explanationMeaning;
	private String explanationExample;
	private String explanationNote;

	private Instant answeredAt;
	private Boolean correct;
	private String selected;
	private List<String> selectedPairs;

	public IssuedOption option(String optionId) {
		return options.stream().filter(o -> o.getOptionId().equals(optionId)).findFirst().orElse(null);
	}

	/** Answer units this item counts for: one per pair for matching, otherwise one. */
	public int unitCount() {
		return pairs != null && !pairs.isEmpty() ? pairs.size() : 1;
	}
}
