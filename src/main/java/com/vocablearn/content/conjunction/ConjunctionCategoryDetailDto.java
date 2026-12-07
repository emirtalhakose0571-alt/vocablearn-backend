package com.vocablearn.content.conjunction;

import com.vocablearn.core.learning.ExerciseType;
import java.util.List;

public record ConjunctionCategoryDetailDto(
		Long id,
		int order,
		String title,
		String usageNote,
		List<ConjunctionEntryDto> entries,
		List<ExerciseType> availableExerciseTypes) {
}
