package com.vocablearn.exercise.engine;

import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.learning.ExerciseType;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class ExerciseGraderFactory {

	private final Map<ExerciseType, ExerciseGrader> gradersByType;

	public ExerciseGraderFactory(List<ExerciseGrader> graders) {
		this.gradersByType = graders.stream()
				.collect(Collectors.toMap(ExerciseGrader::supports, Function.identity()));
	}

	public ExerciseGrader get(ExerciseType type) {
		ExerciseGrader grader = gradersByType.get(type);
		if (grader == null) {
			throw new BadRequestException("Unsupported exercise type: " + type);
		}
		return grader;
	}
}
