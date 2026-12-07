package com.vocablearn.adaptive.dto;

import java.util.List;

/**
 * One item of a session. Nothing here reveals the answer before grading:
 * option ids are opaque ({@code o1..o5}, or A–E for past-exam questions).
 * MATCHING uses {@code left}/{@code right} instead of {@code options}.
 */
public record AdaptiveItemDto(
		String itemId,
		String type,
		String template,
		String reason,
		String skillLabel,
		String instruction,
		String prompt,
		String hint,
		List<OptionDto> options,
		List<PairSideDto> left,
		List<PairSideDto> right,
		int unitCount,
		boolean answered,
		ItemFeedbackDto feedback) {
}
