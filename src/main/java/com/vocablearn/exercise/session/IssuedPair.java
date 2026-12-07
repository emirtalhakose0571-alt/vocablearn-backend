package com.vocablearn.exercise.session;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One matching pair: {@code leftId} belongs with {@code rightId}. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class IssuedPair {

	private String leftId;
	private String leftText;
	private String rightId;
	private String rightText;
	private String conceptKey;
	private String skillKey;
	private String reason;
	private Boolean correct;
}
