package com.vocablearn.exercise.session;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** An option as shown (opaque id + text); {@code ref} / {@code conceptKey} stay server-side. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class IssuedOption {

	private String optionId;
	private String text;
	private String conceptKey;
	private String skillKey;
	/** Producer-specific reference, e.g. the entity id behind this option. */
	private String ref;
	private String meaning;

	public IssuedOption(String optionId, String text, String conceptKey, String skillKey) {
		this(optionId, text, conceptKey, skillKey, null, null);
	}
}
