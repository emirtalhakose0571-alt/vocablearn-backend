package com.vocablearn.adaptive.dto;

import java.util.List;

/** {@code selectedOptionId} for choice items; {@code pairs} (covering every left id once) for MATCHING. */
public record ItemAnswerDto(String itemId, String selectedOptionId, List<PairAnswerDto> pairs) {
}
