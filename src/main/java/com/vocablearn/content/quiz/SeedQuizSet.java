package com.vocablearn.content.quiz;

import java.util.List;

public record SeedQuizSet(
		int order,
		String title,
		String description,
		String kind,
		List<SeedQuizQuestion> questions) {
}
